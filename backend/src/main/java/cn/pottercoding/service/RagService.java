package cn.pottercoding.service;

import cn.pottercoding.client.ChatClient;
import cn.pottercoding.client.EmbeddingClient;
import cn.pottercoding.model.ChatSession;
import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.model.KnowledgeBase;
import cn.pottercoding.model.RagAnswer;
import cn.pottercoding.model.RagRef;
import cn.pottercoding.service.chunk.ChunkOptions;
import cn.pottercoding.service.chunk.ChunkingService;
import cn.pottercoding.utils.MilvusUtil;
import cn.pottercoding.utils.PdfReaderUtil;
import cn.pottercoding.utils.TextSplitterUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * RAG 主流程：文档入库（解析 -> 分块 -> 向量化 -> 写入对应知识库集合）与多知识库检索问答。
 * <p>
 * 多知识库约定：一个知识库 = 一个 Milvus 集合。检索时先按 {@code kbIds} 取知识库元数据，
 * 再按向量模型分组（不同模型的向量空间与分数不可比），最后在应用层合并排序。
 */
@Service
@RequiredArgsConstructor
public class RagService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ChatClient chatClient;

    private final EmbeddingClient embeddingClient;

    private final MilvusUtil milvusUtil;

    private final DocumentRegistry documentRegistry;

    private final ChatHistoryService chatHistoryService;

    private final KbService kbService;

    /**
     * 分块策略路由（按知识库配置 → 全局配置 → fixed 降级）
     */
    private final ChunkingService chunkingService;

    /**
     * 每个分块的 token 预算，见 application.yml 的 rag.chunk-size-tokens
     */
    @Value("${rag.chunk-size-tokens:400}")
    private int chunkSizeTokens = TextSplitterUtil.DEFAULT_CHUNK_TOKENS;

    /**
     * 相邻分块的重叠比例（0~0.5），见 application.yml 的 rag.chunk-overlap-ratio
     */
    @Value("${rag.chunk-overlap-ratio:0.12}")
    private double chunkOverlapRatio = TextSplitterUtil.DEFAULT_OVERLAP_RATIO;

    /**
     * 一次问答最终保留的片段数（多个知识库的检索结果合并后再截断）
     */
    @Value("${milvus.search-top-k:5}")
    private int searchTopK;

    /**
     * 解析 PDF 输入流 -> 文本分块 -> 向量化 -> 存入指定知识库的 Milvus 集合，并登记元数据。
     * 同一知识库内同名文件重复上传时会先清除旧数据，避免知识库出现重复内容。
     */
    public DocumentMeta importPdf(String kbId, InputStream in, String fileName, long sizeBytes) throws Exception {
        KnowledgeBase kb = kbService.require(kbId);

        String pdfText = PdfReaderUtil.readPdfToString(in);
        // 分块策略：知识库自己配置的优先，空则跟随全局 rag.chunk-strategy，异常自动回退 fixed
        List<String> chunks = chunkingService.split(pdfText, kb.chunkStrategy(),
                new ChunkOptions(chunkSizeTokens, chunkOverlapRatio,
                        kb.embeddingModel(), kb.vectorDim()));
        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("未能从 PDF 中解析出文本内容");
        }

        // 先完成向量化（最容易失败的一步），再动旧数据：中途失败时旧版本仍然可用
        List<List<Float>> vectors = embeddingClient.embedAll(chunks, kb.embeddingModel(), kb.vectorDim());

        String docId = UUID.randomUUID().toString();
        kbService.ensureReady(kb);

        // 同名文件重复上传：先清理旧分块，避免知识库里出现两份内容
        documentRegistry.findByFileName(kb.id(), fileName).ifPresent(old -> {
            milvusUtil.deleteDocument(kb.collectionName(), old.id(), old.fileName());
            documentRegistry.remove(old.id());
        });

        // 一次请求写入全部分块，避免"每个分块一次网络往返"
        milvusUtil.insertBatch(kb.collectionName(), chunks, vectors, docId, fileName);

        DocumentMeta meta = new DocumentMeta(
                docId,
                kb.id(),
                fileName,
                chunks.size(),
                sizeBytes,
                OffsetDateTime.now().toString());
        documentRegistry.add(meta);
        return meta;
    }

    /**
     * 指定知识库下的文档列表
     */
    public List<DocumentMeta> listDocuments(String kbId) {
        return documentRegistry.list(kbService.require(kbId).id());
    }

    /**
     * 全部知识库的文档列表（用户端侧边栏统计用）
     */
    public List<DocumentMeta> listAllDocuments() {
        return documentRegistry.listAll();
    }

    /**
     * 删除指定文档（按文档 ID 删除 Milvus 中的全部分块）
     */
    public void deleteDocument(String kbId, String docId) {
        KnowledgeBase kb = kbService.require(kbId);
        DocumentMeta meta = documentRegistry.find(docId)
                .orElseThrow(() -> new IllegalArgumentException("文档不存在：" + docId));
        if (!Objects.equals(meta.kbId(), kb.id())) {
            throw new IllegalArgumentException("文档不属于该知识库：" + docId);
        }
        // 先确保字段缓存可用：新 schema 按 doc_id 精确删除，旧 schema 退化为按文件名
        kbService.ensureReady(kb);
        milvusUtil.deleteDocument(kb.collectionName(), meta.id(), meta.fileName());
        documentRegistry.remove(meta.id());
    }

    /**
     * 清空指定知识库的文档（保留集合本身）
     */
    public void clearDocuments(String kbId) {
        KnowledgeBase kb = kbService.require(kbId);
        kbService.ensureReady(kb);
        milvusUtil.deleteAll(kb.collectionName());
        documentRegistry.clear(kb.id());
    }

    /**
     * 知识库列表（问答页的知识库选择器）
     */
    public List<KnowledgeBase> listKnowledgeBases() {
        return kbService.list();
    }

    /**
     * RAG 问答核心逻辑（流式）：问题向量化 -> 多知识库检索（阈值过滤）-> 拼接提示词 -> 逐段生成答案。
     * 每收到一个增量片段就回调 onDelta，返回本次检索命中的参考片段（含来源与相似度）。
     *
     * @param kbIds 参与检索的知识库；为空表示使用默认知识库
     */
    public List<RagRef> askStream(String question, List<String> kbIds, Consumer<String> onDelta) throws Exception {
        List<RagRef> refs = searchAcross(kbIds, question);

        // 没有命中任何片段时明确告知模型，避免它把空上下文当成“随便答”
        String context = refs.isEmpty()
                ? "（知识库中没有检索到与问题相关的内容）"
                : refs.stream().map(RagRef::text).collect(Collectors.joining("\n"));

        String prompt = "基于以下文档内容回答问题，不要编造答案：\n" +
                "文档内容：" + context +
                "\n用户问题：" + question;

        chatClient.stream(prompt, onDelta);
        return refs;
    }

    /**
     * 单知识库（默认知识库）流式问答，兼容旧调用
     */
    public List<RagRef> askStream(String question, Consumer<String> onDelta) throws Exception {
        return askStream(question, null, onDelta);
    }

    /**
     * 多知识库检索：按向量模型分组向量化，各集合检索后合并排序取 topK
     */
    public List<RagRef> searchAcross(List<String> kbIds, String question) {
        List<KnowledgeBase> candidates = resolveKnowledgeBases(kbIds).stream()
                .filter(kb -> kb.docCount() > 0)
                .toList();
        if (candidates.isEmpty()) {
            return List.of();
        }

        // 不同 embedding 模型的向量空间不同，必须分组分别向量化（同组内一次请求复用）
        Map<String, List<KnowledgeBase>> byModel = candidates.stream()
                .collect(Collectors.groupingBy(
                        kb -> kb.embeddingModel() + "#" + kb.vectorDim(),
                        LinkedHashMap::new,
                        Collectors.toList()));

        List<RagRef> merged = new ArrayList<>();
        for (List<KnowledgeBase> group : byModel.values()) {
            KnowledgeBase head = group.get(0);
            List<Float> queryVector = embeddingClient.embed(question, head.embeddingModel(), head.vectorDim());
            for (KnowledgeBase kb : group) {
                kbService.ensureReady(kb);
                merged.addAll(milvusUtil.search(kb.collectionName(), queryVector));
            }
        }

        merged.sort(Comparator.comparingDouble(RagRef::score).reversed());
        if (searchTopK > 0 && merged.size() > searchTopK) {
            return new ArrayList<>(merged.subList(0, searchTopK));
        }
        return merged;
    }

    private List<KnowledgeBase> resolveKnowledgeBases(List<String> kbIds) {
        List<String> ids;
        if (kbIds == null || kbIds.isEmpty()) {
            ids = List.of(kbService.defaultKbId());
        } else {
            ids = kbIds.stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(id -> !id.isEmpty())
                    .distinct()
                    .toList();
            if (ids.isEmpty()) {
                ids = List.of(kbService.defaultKbId());
            }
        }
        List<KnowledgeBase> kbs = new ArrayList<>(ids.size());
        for (String id : ids) {
            kbs.add(kbService.require(id));
        }
        return kbs;
    }

    /**
     * RAG 问答核心逻辑：阻塞等待完整答案（内部复用流式接口）
     */
    public RagAnswer ask(String question, List<String> kbIds) throws Exception {
        StringBuilder answer = new StringBuilder();
        List<RagRef> refs = askStream(question, kbIds, answer::append);
        return new RagAnswer(answer.toString(), refs);
    }

    public RagAnswer ask(String question) throws Exception {
        return ask(question, null);
    }

    /**
     * 不带会话记录的问答（兼容旧接口）
     */
    public String ragChat(String question) throws Exception {
        return ask(question).answer();
    }

    /**
     * 带会话记录的流式问答：先落库提问，再检索生成，生成结束后落库回答。
     * sessionId 为空时退化为普通流式问答。
     */
    public RagAnswer chatStream(String question, String sessionId, String userId,
                                List<String> kbIds, Consumer<String> onDelta) throws Exception {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("问题不能为空");
        }
        if (sessionId == null || sessionId.isBlank()) {
            StringBuilder answer = new StringBuilder();
            List<RagRef> refs = askStream(question, kbIds, delta -> {
                answer.append(delta);
                onDelta.accept(delta);
            });
            return new RagAnswer(answer.toString(), refs);
        }

        ChatSession session = chatHistoryService.requireSession(sessionId);
        if (userId != null && !userId.isBlank() && !userId.equals(session.userId())) {
            throw new IllegalArgumentException("无权访问该会话");
        }

        chatHistoryService.appendMessage(sessionId, session.userId(),
                ChatHistoryService.ROLE_USER, question, null);

        StringBuilder answer = new StringBuilder();
        List<RagRef> refs;
        try {
            refs = askStream(question, kbIds, delta -> {
                answer.append(delta);
                onDelta.accept(delta);
            });
        } catch (Exception e) {
            // 生成中途失败（如客户端断开 / 上游超时）：保留已生成内容，避免历史里只剩提问
            if (!answer.isEmpty()) {
                chatHistoryService.appendMessage(sessionId, session.userId(),
                        ChatHistoryService.ROLE_ASSISTANT, answer + "\n\n（回答中断）", null);
            }
            throw e;
        }

        chatHistoryService.appendMessage(sessionId, session.userId(),
                ChatHistoryService.ROLE_ASSISTANT, answer.toString(), toJson(refs));
        return new RagAnswer(answer.toString(), refs);
    }

    /**
     * 使用默认知识库的流式问答（兼容旧调用）
     */
    public RagAnswer chatStream(String question, String sessionId, String userId,
                                Consumer<String> onDelta) throws Exception {
        return chatStream(question, sessionId, userId, null, onDelta);
    }

    /**
     * 带会话记录的问答（非流式，兼容旧接口）
     */
    public RagAnswer chat(String question, String sessionId, String userId, List<String> kbIds) throws Exception {
        return chatStream(question, sessionId, userId, kbIds, delta -> {
        });
    }

    public RagAnswer chat(String question, String sessionId, String userId) throws Exception {
        return chat(question, sessionId, userId, null);
    }

    private static String toJson(List<RagRef> refs) {
        try {
            return OBJECT_MAPPER.writeValueAsString(refs);
        } catch (Exception e) {
            return null;
        }
    }
}

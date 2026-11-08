package cn.pottercoding.service;

import cn.pottercoding.client.ChatClient;
import cn.pottercoding.client.EmbeddingClient;
import cn.pottercoding.model.ChatSession;
import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.model.RagAnswer;
import cn.pottercoding.model.RagRef;
import cn.pottercoding.utils.MilvusUtil;
import cn.pottercoding.utils.PdfReaderUtil;
import cn.pottercoding.utils.TextSplitterUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RagService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ChatClient chatClient;

    private final EmbeddingClient embeddingClient;

    private final MilvusUtil milvusUtil;

    private final DocumentRegistry documentRegistry;

    private final ChatHistoryService chatHistoryService;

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
     * 按本地路径导入 PDF（兼容原有 /import 接口）
     */
    public DocumentMeta importPdfByPath(String pdfPath) throws Exception {
        File file = new File(pdfPath);
        if (!file.isFile()) {
            throw new IllegalArgumentException("文件不存在：" + pdfPath);
        }
        try (InputStream in = new FileInputStream(file)) {
            return importPdf(in, file.getName(), file.length());
        }
    }

    /**
     * 解析 PDF 输入流 -> 文本分块 -> 向量化 -> 存入 Milvus，并登记元数据。
     * 同名文件重复上传时会先清除旧数据，避免知识库出现重复内容。
     */
    public DocumentMeta importPdf(InputStream in, String fileName, long sizeBytes) throws Exception {
        String pdfText = PdfReaderUtil.readPdfToString(in);
        List<String> chunks = TextSplitterUtil.splitText(pdfText, chunkSizeTokens, chunkOverlapRatio);
        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("未能从 PDF 中解析出文本内容");
        }

        // 先完成向量化（最容易失败的一步），再动旧数据：中途失败时旧版本仍然可用
        List<List<Float>> vectors = embeddingClient.embedAll(chunks);

        // 同名文件重复上传：先清理旧分块，避免知识库里出现两份内容
        documentRegistry.findByFileName(fileName).ifPresent(old -> {
            milvusUtil.deleteBySource(fileName);
            documentRegistry.remove(old.id());
        });

        // 一次请求写入全部分块，避免"每个分块一次网络往返"
        milvusUtil.insertBatch(chunks, vectors, fileName);

        DocumentMeta meta = new DocumentMeta(
                UUID.randomUUID().toString(),
                fileName,
                chunks.size(),
                sizeBytes,
                OffsetDateTime.now().toString());
        documentRegistry.add(meta);
        return meta;
    }

    public List<DocumentMeta> listDocuments() {
        return documentRegistry.list();
    }

    /**
     * 删除指定文档（按 id 找到文件名，再按文件名删除 Milvus 中的全部分块）
     */
    public void deleteDocument(String id) {
        DocumentMeta meta = documentRegistry.find(id)
                .orElseThrow(() -> new IllegalArgumentException("文档不存在：" + id));
        milvusUtil.deleteBySource(meta.fileName());
        documentRegistry.remove(id);
    }

    /**
     * 清空知识库
     */
    public void clearDocuments() {
        milvusUtil.deleteAll();
        documentRegistry.clear();
    }

    /**
     * RAG 问答核心逻辑（流式）：问题向量化 -> 相似片段检索（阈值过滤）-> 拼接提示词 -> 逐段生成答案。
     * 每收到一个增量片段就回调 onDelta，返回本次检索命中的参考片段（含来源与相似度）。
     */
    public List<RagRef> askStream(String question, Consumer<String> onDelta) throws Exception {
        List<Float> queryVector = embeddingClient.embed(question);
        List<RagRef> refs = milvusUtil.searchSimilarChunks(queryVector);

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
     * RAG 问答核心逻辑：阻塞等待完整答案（内部复用流式接口）
     */
    public RagAnswer ask(String question) throws Exception {
        StringBuilder answer = new StringBuilder();
        List<RagRef> refs = askStream(question, answer::append);
        return new RagAnswer(answer.toString(), refs);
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
                                Consumer<String> onDelta) throws Exception {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("问题不能为空");
        }
        if (sessionId == null || sessionId.isBlank()) {
            StringBuilder answer = new StringBuilder();
            List<RagRef> refs = askStream(question, delta -> {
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
            refs = askStream(question, delta -> {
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
     * 带会话记录的问答（非流式，兼容旧接口）
     */
    public RagAnswer chat(String question, String sessionId, String userId) throws Exception {
        return chatStream(question, sessionId, userId, delta -> {
        });
    }

    private static String toJson(List<RagRef> refs) {
        try {
            return OBJECT_MAPPER.writeValueAsString(refs);
        } catch (Exception e) {
            return null;
        }
    }
}

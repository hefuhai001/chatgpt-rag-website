package cn.pottercoding.service;

import cn.pottercoding.client.ChatClient;
import cn.pottercoding.client.EmbeddingClient;
import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.utils.MilvusUtil;
import cn.pottercoding.utils.PdfReaderUtil;
import cn.pottercoding.utils.TextSplitterUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RagService {

    private final ChatClient chatClient;

    private final EmbeddingClient embeddingClient;

    private final MilvusUtil milvusUtil;

    private final DocumentRegistry documentRegistry;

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
        List<String> chunks = TextSplitterUtil.splitText(pdfText);
        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("未能从 PDF 中解析出文本内容");
        }

        documentRegistry.findByFileName(fileName).ifPresent(old -> {
            milvusUtil.deleteBySource(fileName);
            documentRegistry.remove(old.id());
        });

        for (String chunk : chunks) {
            milvusUtil.insertData(chunk, embeddingClient.embed(chunk), fileName);
        }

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
     * RAG 问答核心逻辑
     */
    public String ragChat(String question) throws Exception {
        // 1. 用户问题向量化
        List<Float> queryVector = embeddingClient.embed(question);

        // 2. 向量库检索相似文本
        List<String> similarTexts = milvusUtil.searchSimilarText(queryVector);

        // 3. 拼接提示词（RAG核心）
        String prompt = "基于以下文档内容回答问题，不要编造答案：\n" +
                "文档内容：" + String.join("\n", similarTexts) +
                "\n用户问题：" + question;

        // 4. 调用大模型生成答案
        return chatClient.chat(prompt);
    }
}

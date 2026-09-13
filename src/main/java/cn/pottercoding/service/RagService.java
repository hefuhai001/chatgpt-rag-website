package cn.pottercoding.service;

import cn.pottercoding.utils.MilvusUtil;
import cn.pottercoding.utils.PdfReaderUtil;
import cn.pottercoding.utils.QianWenUtil;
import cn.pottercoding.utils.TextSplitterUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RagService {
    private final QianWenUtil qianWenUtil;

    private final MilvusUtil milvusUtil;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 上传PDF并向量化入库（初始化数据）
     */
    public void uploadPdfAndInitData(String pdfPath) throws Exception {
        // 1. 读取PDF
        String pdfText = PdfReaderUtil.readPdfToString(pdfPath);

        // 2. 文本分块
        List<String> chunks = TextSplitterUtil.splitText(pdfText);

        // 3. 逐块向量化+存入Milvus
        for (String chunk : chunks) {
            List<Float> vector = qianWenUtil.textToEmbedding(chunk);
            milvusUtil.insertData(chunk, vector);
        }
    }

    /**
     * RAG 问答核心逻辑
     */
    public String ragChat(String question) throws Exception {
        // 1. 用户问题向量化
        List<Float> queryVector = qianWenUtil.textToEmbedding(question);

        // 2. 向量库检索相似文本
        List<String> similarTexts = milvusUtil.searchSimilarText(queryVector);

        // 3. 拼接提示词（RAG核心）
        String prompt = "基于以下文档内容回答问题，不要编造答案：\n" +
                "文档内容：" + String.join("\n", similarTexts) +
                "\n用户问题：" + question;

        // 4. 调用大模型生成答案
        return qianWenUtil.llmChat(prompt);
    }
}

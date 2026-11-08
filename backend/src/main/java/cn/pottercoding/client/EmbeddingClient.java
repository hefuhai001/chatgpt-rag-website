package cn.pottercoding.client;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.embeddings.CreateEmbeddingResponse;
import com.openai.models.embeddings.Embedding;
import com.openai.models.embeddings.EmbeddingCreateParams;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 向量化（Embedding）客户端（OpenAI 兼容协议）。
 * 默认对接阿里云百炼 text-embedding-v4；DeepSeek 官方不提供 Embedding 接口，因此单独配置。
 */
@Component
public class EmbeddingClient {

    /**
     * 向量化模型 API Key
     */
    @Value("${embedding.api-key:}")
    private String apiKey;

    /**
     * OpenAI 兼容接口地址
     */
    @Value("${embedding.base-url:https://dashscope.aliyuncs.com/compatible-mode/v1}")
    private String baseUrl;

    /**
     * 向量化模型名称
     */
    @Value("${embedding.model:text-embedding-v4}")
    private String model;

    /**
     * 输出向量维度，必须与 milvus.vector-dim 一致；<=0 时不传该参数（部分模型不支持）
     */
    @Value("${embedding.dimensions:${milvus.vector-dim:1024}}")
    private int dimensions;

    /**
     * 单次请求最多提交的文本条数（百炼 text-embedding-v4 上限为 10）
     */
    @Value("${embedding.batch-size:10}")
    private int batchSize;

    private OpenAIClient client;

    /**
     * 初始化 OpenAI 兼容客户端（等待 apiKey 注入完成后再构建）
     */
    @PostConstruct
    public void init() {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "未配置向量化模型 API Key，请先设置环境变量 EMBEDDING_API_KEY 或 DASHSCOPE_API_KEY");
        }
        this.client = OpenAIOkHttpClient.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .build();
    }

    /**
     * 单条文本转向量
     */
    public List<Float> embed(String text) {
        List<List<Float>> vectors = embedAll(List.of(text));
        return vectors.get(0);
    }

    /**
     * 批量文本转向量：按 embedding.batch-size 切批，结果顺序与入参一致。
     * 入库时一次性向量化整篇文档，避免"每个分块一次 HTTP 请求"。
     */
    public List<List<Float>> embedAll(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        int size = batchSize > 0 ? batchSize : 10;
        List<List<Float>> vectors = new ArrayList<>(texts.size());
        for (int start = 0; start < texts.size(); start += size) {
            int end = Math.min(start + size, texts.size());
            vectors.addAll(embedBatch(texts.subList(start, end)));
        }
        return vectors;
    }

    private List<List<Float>> embedBatch(List<String> batch) {
        EmbeddingCreateParams.Builder builder = EmbeddingCreateParams.builder()
                .model(model)
                .input(EmbeddingCreateParams.Input.ofArrayOfStrings(batch));
        // 仅 text-embedding-v3/v4、text-embedding-3 等模型支持自定义维度
        if (dimensions > 0) {
            builder.dimensions(dimensions);
        }

        List<Embedding> data;
        try {
            CreateEmbeddingResponse response = client.embeddings().create(builder.build());
            data = new ArrayList<>(response.data());
        } catch (Exception e) {
            throw new IllegalStateException(buildErrorMessage(e), e);
        }

        // 按 index 排序，避免服务端乱序返回导致向量与分块错位
        data.sort(Comparator.comparingLong(Embedding::index));
        if (data.size() != batch.size()) {
            throw new IllegalStateException("向量化返回条数与请求不一致：请求 " + batch.size()
                    + " 条，返回 " + data.size() + " 条");
        }

        List<List<Float>> vectors = new ArrayList<>(data.size());
        for (Embedding embedding : data) {
            vectors.add(embedding.embedding());
        }
        return vectors;
    }

    /**
     * 把服务商的错误码翻译成可执行的排查提示，避免把账号问题误判成参数问题
     */
    private String buildErrorMessage(Exception e) {
        String raw = String.valueOf(e.getMessage());
        String hint;
        if (raw.contains("Arrearage") || raw.contains("overdue-payment")
                || raw.contains("account is in good standing")) {
            hint = "阿里云百炼账号已欠费或未结清账单，请先到 https://bailian.console.aliyun.com 充值/结清欠款；"
                    + "如需立即恢复，可通过 EMBEDDING_BASE_URL / EMBEDDING_MODEL / EMBEDDING_API_KEY 切换到其他向量化服务";
        } else if (raw.contains("InvalidApiKey") || raw.contains("invalid_api_key")) {
            hint = "向量化模型 API Key 无效，请检查 EMBEDDING_API_KEY（或 DASHSCOPE_API_KEY）";
        } else if (raw.contains("ModelNotFound") || raw.contains("model not exist")
                || raw.contains("InvalidParameter.Model")) {
            hint = "模型 " + model + " 未开通或名称错误，请在百炼控制台开通该模型，或修改 EMBEDDING_MODEL";
        } else if (raw.contains("Throttling")) {
            hint = "请求被限流，请降低并发或稍后重试";
        } else {
            hint = "请检查 EMBEDDING_BASE_URL / EMBEDDING_MODEL / EMBEDDING_API_KEY 配置";
        }
        return "向量化请求失败（模型 " + model + "）：" + hint + "。原始响应：" + raw;
    }
}

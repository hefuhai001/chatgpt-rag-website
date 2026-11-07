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
     * 文本转向量
     */
    public List<Float> embed(String text) {
        EmbeddingCreateParams.Builder builder = EmbeddingCreateParams.builder()
                .model(model)
                .input(EmbeddingCreateParams.Input.ofString(text));
        // 仅 text-embedding-v3/v4、text-embedding-3 等模型支持自定义维度
        if (dimensions > 0) {
            builder.dimensions(dimensions);
        }

        try {
            CreateEmbeddingResponse response = client.embeddings().create(builder.build());
            List<Embedding> embeddingList = response.data();
            List<Float> vector = new ArrayList<>();
            for (Embedding embedding : embeddingList) {
                vector.addAll(embedding.embedding());
            }
            return vector;
        } catch (Exception e) {
            throw new IllegalStateException("向量化请求失败（模型 " + model + "）：" + e.getMessage(), e);
        }
    }
}

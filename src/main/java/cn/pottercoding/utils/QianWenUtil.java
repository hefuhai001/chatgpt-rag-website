package cn.pottercoding.utils;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionMessage;
import com.openai.models.embeddings.CreateEmbeddingResponse;
import com.openai.models.embeddings.Embedding;
import com.openai.models.embeddings.EmbeddingCreateParams;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class QianWenUtil {
    /**
     * 通义千问 API Key，对应 application.yml 的 dashscope.api-key
     */
    @Value("${dashscope.api-key:}")
    private String apiKey;

    /**
     * DashScope OpenAI 兼容接口地址
     */
    @Value("${dashscope.base-url:https://dashscope.aliyuncs.com/compatible-mode/v1}")
    private String baseUrl;

    /**
     * 对话模型名称
     */
    @Value("${dashscope.llm-model:qwen-plus}")
    private String llmModel;

    /**
     * 向量化（Embedding）模型名称
     */
    @Value("${dashscope.embedding-model:text-embedding-v4}")
    private String embeddingModel;

    /**
     * 系统提示词
     */
    private static final String SYSTEM_PROMPT = "作为一个专业的技术开发支持客服，你具备深厚的问题解决能力。请针对用户提出的问题，提供详细的解答步骤或有效的解决方案，并且考虑到用户的水平可能有所不同，请尽可能地简化语言。";


    @Value("${milvus.vector-dim}")
    private int vectorDim;

    private OpenAIClient client;

    /**
     * 初始化 OpenAI 兼容客户端（等待 apiKey 注入完成后再构建）
     */
    @PostConstruct
    public void init() {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "未配置通义千问 API Key，请先设置环境变量 DASHSCOPE_API_KEY");
        }
        this.client = OpenAIOkHttpClient.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .build();
    }

    public List<Float> textToEmbedding(String text) {
        // 创建向量化请求参数
        EmbeddingCreateParams params = EmbeddingCreateParams.builder()
                .model(embeddingModel)
                .input(EmbeddingCreateParams.Input.ofString(text))
                // 指定向量维度（仅 text-embedding-v3及 text-embedding-v4支持该参数）
                .dimensions(vectorDim)
                .build();

        try {
            // 发送请求并获取响应
            CreateEmbeddingResponse response = client.embeddings().create(params);
            System.out.println(response);
            List<Embedding> embeddingList = response.data();
            List<Float> vector = new ArrayList<>();
            for (Embedding embedding : embeddingList) {
                vector.addAll(embedding.embedding());
            }
            return vector;
        } catch (Exception e) {
            System.err.println("请求出错，请查看错误码对照网页：");
            System.err.println("https://help.aliyun.com/zh/model-studio/faq-about-alibaba-cloud-model-studio?spm=a2c4g.11186623.help-menu-2400256.d_0_17_0.18733a66lTrcHv#1c38f58abfcml");
            System.err.println("错误详情：" + e.getMessage());
            e.printStackTrace();
        }

        return new ArrayList<>();
    }

    public String llmChat(String prompt) {
        ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .addSystemMessage(SYSTEM_PROMPT)
                .addUserMessage(prompt)
                .model(llmModel)
                .build();

        ChatCompletion chatCompletion = client.chat().completions().create(params);
        ChatCompletionMessage completionMessage = chatCompletion.choices().get(0).message();
        return completionMessage.content().orElse("");
    }
}

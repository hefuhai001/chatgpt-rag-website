package cn.pottercoding.client;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.core.http.StreamResponse;
import com.openai.models.chat.completions.ChatCompletionChunk;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;

/**
 * 对话模型客户端（OpenAI 兼容协议）。
 * 默认对接 DeepSeek，也可通过 chat.base-url 换成任意兼容 OpenAI 协议的服务。
 */
@Component
public class ChatClient {

    /**
     * 系统提示词
     */
    private static final String SYSTEM_PROMPT = "作为一个专业的技术开发支持客服，你具备深厚的问题解决能力。请针对用户提出的问题，提供详细的解答步骤或有效的解决方案，并且考虑到用户的水平可能有所不同，请尽可能地简化语言。";

    /**
     * 对话模型 API Key
     */
    @Value("${chat.api-key:}")
    private String apiKey;

    /**
     * OpenAI 兼容接口地址
     */
    @Value("${chat.base-url:https://api.deepseek.com/v1}")
    private String baseUrl;

    /**
     * 对话模型名称
     */
    @Value("${chat.model:deepseek-chat}")
    private String model;

    private OpenAIClient client;

    /**
     * 初始化 OpenAI 兼容客户端（等待 apiKey 注入完成后再构建）
     */
    @PostConstruct
    public void init() {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "未配置对话模型 API Key，请先设置环境变量 DEEPSEEK_API_KEY");
        }
        this.client = OpenAIOkHttpClient.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .build();
    }

    /**
     * 流式发起一次单轮对话：每收到一个增量片段就回调 onDelta，方法在流结束后返回。
     */
    public void stream(String prompt, Consumer<String> onDelta) {
        ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .addSystemMessage(SYSTEM_PROMPT)
                .addUserMessage(prompt)
                .model(model)
                .build();

        try (StreamResponse<ChatCompletionChunk> response =
                     client.chat().completions().createStreaming(params)) {
            response.stream().forEach(chunk -> chunk.choices().forEach(choice ->
                    choice.delta().content().ifPresent(onDelta)));
        }
    }
}

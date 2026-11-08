package cn.pottercoding.model;

/**
 * 对话消息记录
 *
 * @param role user / assistant
 * @param refs 回答引用的知识库片段（JSON 数组字符串），提问消息为 null
 */
public record ChatMessage(
        String id,
        String sessionId,
        String userId,
        String role,
        String content,
        String refs,
        String createdAt
) {
}

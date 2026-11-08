package cn.pottercoding.model;

/**
 * 对话会话
 */
public record ChatSession(
        String id,
        String userId,
        String title,
        int messageCount,
        String createdAt,
        String updatedAt
) {
}

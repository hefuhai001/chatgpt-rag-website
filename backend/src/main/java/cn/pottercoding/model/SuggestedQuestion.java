package cn.pottercoding.model;

/**
 * 问答页"试试问"推荐问题
 *
 * @param label   按钮展示文本
 * @param question 点击后发送的问题
 * @param icon    lucide 图标名
 */
public record SuggestedQuestion(
        String id,
        String label,
        String question,
        String icon,
        int sortOrder,
        boolean enabled,
        String createdAt
) {
}

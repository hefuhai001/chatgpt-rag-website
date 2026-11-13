package cn.pottercoding.entity;

import cn.pottercoding.model.SuggestedQuestion;
import cn.pottercoding.utils.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 问答页"试试问"推荐问题实体（表 {@code rag_suggested_question}）
 * <p>
 * 由后台维护，前端只读取 {@code enabled=1} 的记录，按 {@code sort_order} 升序展示。
 */
@Entity
@Table(name = "rag_suggested_question")
@Getter
@Setter
@NoArgsConstructor
public class SuggestedQuestionEntity {

    /**
     * 默认图标（lucide 图标名），前端用 v-icon 渲染
     */
    public static final String DEFAULT_ICON = "help-circle";

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    /**
     * 按钮上的短标签
     */
    @Column(name = "label", length = 64, nullable = false)
    private String label;

    /**
     * 点击后实际发送给模型的问题
     */
    @Column(name = "question", length = 512, nullable = false)
    private String question;

    @Column(name = "icon", length = 64, nullable = false)
    private String icon = DEFAULT_ICON;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public SuggestedQuestion toModel() {
        return new SuggestedQuestion(
                id,
                label,
                question,
                icon,
                sortOrder,
                enabled,
                TimeUtil.toIsoString(createdAt));
    }
}

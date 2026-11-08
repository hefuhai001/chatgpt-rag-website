package cn.pottercoding.entity;

import cn.pottercoding.model.ChatSession;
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
 * 会话实体（表 {@code chat_session}）
 */
@Entity
@Table(name = "chat_session")
@Getter
@Setter
@NoArgsConstructor
public class ChatSessionEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "user_id", length = 64, nullable = false)
    private String userId;

    @Column(name = "title", length = 128, nullable = false)
    private String title;

    @Column(name = "message_count", nullable = false)
    private int messageCount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public ChatSession toModel() {
        return new ChatSession(
                id,
                userId,
                title,
                messageCount,
                TimeUtil.toIsoString(createdAt),
                TimeUtil.toIsoString(updatedAt));
    }

    public static ChatSessionEntity from(ChatSession session) {
        ChatSessionEntity entity = new ChatSessionEntity();
        entity.setId(session.id());
        entity.setUserId(session.userId());
        entity.setTitle(session.title());
        entity.setMessageCount(session.messageCount());
        return entity;
    }
}

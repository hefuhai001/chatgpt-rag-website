package cn.pottercoding.entity;

import cn.pottercoding.model.ChatMessage;
import cn.pottercoding.utils.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 对话消息实体（表 {@code chat_message}）
 */
@Entity
@Table(name = "chat_message")
@Getter
@Setter
@NoArgsConstructor
public class ChatMessageEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "session_id", length = 64, nullable = false)
    private String sessionId;

    @Column(name = "user_id", length = 64, nullable = false)
    private String userId;

    @Column(name = "role", length = 16, nullable = false)
    private String role;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "refs", columnDefinition = "TEXT")
    private String refs;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public ChatMessage toModel() {
        return new ChatMessage(id, sessionId, userId, role, content, refs,
                TimeUtil.toIsoString(createdAt));
    }

    public static ChatMessageEntity from(ChatMessage message) {
        ChatMessageEntity entity = new ChatMessageEntity();
        entity.setId(message.id());
        entity.setSessionId(message.sessionId());
        entity.setUserId(message.userId());
        entity.setRole(message.role());
        entity.setContent(message.content());
        entity.setRefs(message.refs());
        return entity;
    }
}

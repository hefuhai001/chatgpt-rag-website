package cn.pottercoding.repository;

import cn.pottercoding.entity.ChatMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 对话记录表 {@code chat_message}
 */
public interface ChatMessageRepository extends JpaRepository<ChatMessageEntity, String> {

    /**
     * 会话内的全部消息，按时间正序
     */
    List<ChatMessageEntity> findBySessionIdOrderByCreatedAtAscIdAsc(String sessionId);

    int countBySessionId(String sessionId);
}

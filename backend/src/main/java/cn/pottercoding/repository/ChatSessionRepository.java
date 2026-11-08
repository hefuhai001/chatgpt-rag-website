package cn.pottercoding.repository;

import cn.pottercoding.entity.ChatSessionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 会话表 {@code chat_session}
 */
public interface ChatSessionRepository extends JpaRepository<ChatSessionEntity, String> {

    /**
     * 某用户的会话列表，按最后活跃时间倒序
     */
    List<ChatSessionEntity> findByUserIdOrderByUpdatedAtDesc(String userId);
}

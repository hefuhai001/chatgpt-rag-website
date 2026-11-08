package cn.pottercoding.repository;

import cn.pottercoding.model.ChatSession;
import cn.pottercoding.utils.JdbcTimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 会话表 {@code chat_session} 的数据访问
 */
@Repository
@RequiredArgsConstructor
public class ChatSessionRepository {

    private static final String COLUMNS = "id, user_id, title, message_count, created_at, updated_at";

    private static final RowMapper<ChatSession> ROW_MAPPER = (rs, rowNum) -> new ChatSession(
            rs.getString("id"),
            rs.getString("user_id"),
            rs.getString("title"),
            rs.getInt("message_count"),
            JdbcTimeUtil.toIsoString(rs.getTimestamp("created_at")),
            JdbcTimeUtil.toIsoString(rs.getTimestamp("updated_at")));

    private final JdbcTemplate jdbcTemplate;

    public Optional<ChatSession> findById(String id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject(
                    "SELECT " + COLUMNS + " FROM chat_session WHERE id = ?", ROW_MAPPER, id));
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    /**
     * 某用户的会话列表，按最后活跃时间倒序
     */
    public List<ChatSession> listByUser(String userId) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM chat_session WHERE user_id = ? ORDER BY updated_at DESC",
                ROW_MAPPER, userId);
    }

    public void insert(ChatSession session) {
        jdbcTemplate.update("""
                        INSERT INTO chat_session (id, user_id, title, message_count)
                        VALUES (?, ?, ?, ?)
                        """,
                session.id(), session.userId(), session.title(), session.messageCount());
    }

    /**
     * 追加一条消息后刷新会话：条数 +1，必要时设置标题（updated_at 由数据库自动维护）
     *
     * @param newTitle 为 null 表示不改标题
     */
    public void touchAfterMessage(String sessionId, String newTitle) {
        if (newTitle == null) {
            jdbcTemplate.update("UPDATE chat_session SET message_count = message_count + 1 WHERE id = ?", sessionId);
        } else {
            jdbcTemplate.update(
                    "UPDATE chat_session SET title = ?, message_count = message_count + 1 WHERE id = ?",
                    newTitle, sessionId);
        }
    }

    public boolean delete(String id) {
        return jdbcTemplate.update("DELETE FROM chat_session WHERE id = ?", id) > 0;
    }
}

package cn.pottercoding.repository;

import cn.pottercoding.model.ChatMessage;
import cn.pottercoding.utils.JdbcTimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 对话记录表 {@code chat_message} 的数据访问
 */
@Repository
@RequiredArgsConstructor
public class ChatMessageRepository {

    private static final RowMapper<ChatMessage> ROW_MAPPER = (rs, rowNum) -> new ChatMessage(
            rs.getString("id"),
            rs.getString("session_id"),
            rs.getString("user_id"),
            rs.getString("role"),
            rs.getString("content"),
            rs.getString("refs"),
            JdbcTimeUtil.toIsoString(rs.getTimestamp("created_at")));

    private final JdbcTemplate jdbcTemplate;

    public void insert(ChatMessage message) {
        jdbcTemplate.update("""
                        INSERT INTO chat_message (id, session_id, user_id, role, content, refs)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """,
                message.id(), message.sessionId(), message.userId(),
                message.role(), message.content(), message.refs());
    }

    /**
     * 会话内的全部消息，按时间正序
     */
    public List<ChatMessage> listBySession(String sessionId) {
        return jdbcTemplate.query("""
                        SELECT id, session_id, user_id, role, content, refs, created_at
                        FROM chat_message
                        WHERE session_id = ?
                        ORDER BY created_at, id
                        """,
                ROW_MAPPER, sessionId);
    }

    public int countBySession(String sessionId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM chat_message WHERE session_id = ?", Integer.class, sessionId);
        return count == null ? 0 : count;
    }
}

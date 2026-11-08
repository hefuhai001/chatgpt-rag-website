package cn.pottercoding.service;

import cn.pottercoding.model.DocumentMeta;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * 已入库文档的元数据登记表，持久化到 MySQL 表 {@code rag_document}。
 * Milvus 只存向量和文本，无法直接列出"有哪些文档"，因此单独维护这份登记表。
 * 表结构见 {@code src/main/resources/db/schema.sql}，应用启动时自动创建。
 */
@Component
@RequiredArgsConstructor
public class DocumentRegistry {

    private static final String COLUMNS = "id, file_name, chunk_count, size_bytes, uploaded_at";

    private static final String INSERT_SQL = """
            INSERT INTO rag_document (id, file_name, chunk_count, size_bytes, uploaded_at)
            VALUES (?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE file_name = VALUES(file_name),
                                    chunk_count = VALUES(chunk_count),
                                    size_bytes = VALUES(size_bytes),
                                    uploaded_at = VALUES(uploaded_at)
            """;

    /**
     * uploadedAt 对外仍是带时区的 ISO 字符串，入库时按数据库时区（serverTimezone）存为 DATETIME
     */
    private static final RowMapper<DocumentMeta> ROW_MAPPER = (rs, rowNum) -> new DocumentMeta(
            rs.getString("id"),
            rs.getString("file_name"),
            rs.getInt("chunk_count"),
            rs.getLong("size_bytes"),
            toIsoString(rs.getTimestamp("uploaded_at")));

    private final JdbcTemplate jdbcTemplate;

    /**
     * 按上传时间倒序返回全部文档
     */
    public List<DocumentMeta> list() {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM rag_document ORDER BY uploaded_at DESC", ROW_MAPPER);
    }

    public Optional<DocumentMeta> find(String id) {
        return queryOne("SELECT " + COLUMNS + " FROM rag_document WHERE id = ?", id);
    }

    /**
     * 按文件名查找（用于"同名文件重复上传时覆盖"）
     */
    public Optional<DocumentMeta> findByFileName(String fileName) {
        return queryOne(
                "SELECT " + COLUMNS + " FROM rag_document WHERE file_name = ? ORDER BY uploaded_at DESC LIMIT 1",
                fileName);
    }

    public void add(DocumentMeta meta) {
        jdbcTemplate.update(INSERT_SQL,
                meta.id(),
                meta.fileName(),
                meta.chunkCount(),
                meta.sizeBytes(),
                toTimestamp(meta.uploadedAt()));
    }

    public boolean remove(String id) {
        return jdbcTemplate.update("DELETE FROM rag_document WHERE id = ?", id) > 0;
    }

    public void clear() {
        jdbcTemplate.update("DELETE FROM rag_document");
    }

    private Optional<DocumentMeta> queryOne(String sql, Object... args) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject(sql, ROW_MAPPER, args));
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    private static Timestamp toTimestamp(String isoDateTime) {
        return Timestamp.from(OffsetDateTime.parse(isoDateTime).toInstant());
    }

    private static String toIsoString(Timestamp timestamp) {
        if (timestamp == null) {
            return null;
        }
        return timestamp.toInstant()
                .atZone(ZoneId.systemDefault())
                .toOffsetDateTime()
                .toString();
    }
}

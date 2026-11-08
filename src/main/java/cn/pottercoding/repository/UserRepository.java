package cn.pottercoding.repository;

import cn.pottercoding.model.SysUser;
import cn.pottercoding.utils.JdbcTimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 用户表 {@code sys_user} 的数据访问
 */
@Repository
@RequiredArgsConstructor
public class UserRepository {

    private static final String COLUMNS = "id, username, password, nickname, enabled, created_at, updated_at";

    private static final RowMapper<SysUser> ROW_MAPPER = (rs, rowNum) -> new SysUser(
            rs.getString("id"),
            rs.getString("username"),
            rs.getString("password"),
            rs.getString("nickname"),
            rs.getBoolean("enabled"),
            JdbcTimeUtil.toIsoString(rs.getTimestamp("created_at")),
            JdbcTimeUtil.toIsoString(rs.getTimestamp("updated_at")));

    private final JdbcTemplate jdbcTemplate;

    public Optional<SysUser> findById(String id) {
        return queryOne("SELECT " + COLUMNS + " FROM sys_user WHERE id = ?", id);
    }

    public Optional<SysUser> findByUsername(String username) {
        return queryOne("SELECT " + COLUMNS + " FROM sys_user WHERE username = ?", username);
    }

    public boolean existsByUsername(String username) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE username = ?", Integer.class, username);
        return count != null && count > 0;
    }

    public void insert(SysUser user) {
        jdbcTemplate.update("""
                        INSERT INTO sys_user (id, username, password, nickname, enabled)
                        VALUES (?, ?, ?, ?, ?)
                        """,
                user.id(), user.username(), user.password(), user.nickname(), user.enabled());
    }

    private Optional<SysUser> queryOne(String sql, Object... args) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject(sql, ROW_MAPPER, args));
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }
}

package cn.pottercoding.entity;

import cn.pottercoding.model.SysUser;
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
 * 用户实体（表 {@code sys_user}）
 */
@Entity
@Table(name = "sys_user")
@Getter
@Setter
@NoArgsConstructor
public class UserEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "username", length = 64, nullable = false, unique = true)
    private String username;

    /**
     * BCrypt 哈希，不存明文
     */
    @Column(name = "password", length = 100, nullable = false)
    private String password;

    @Column(name = "nickname", length = 64, nullable = false)
    private String nickname;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public SysUser toModel() {
        return new SysUser(
                id,
                username,
                password,
                nickname,
                enabled,
                TimeUtil.toIsoString(createdAt),
                TimeUtil.toIsoString(updatedAt));
    }

    public static UserEntity from(SysUser user) {
        UserEntity entity = new UserEntity();
        entity.setId(user.id());
        entity.setUsername(user.username());
        entity.setPassword(user.password());
        entity.setNickname(user.nickname());
        entity.setEnabled(user.enabled());
        return entity;
    }
}

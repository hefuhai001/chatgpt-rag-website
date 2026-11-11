package cn.pottercoding.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 用户-角色关联实体（表 {@code sys_user_role}）。
 * <p>
 * 主键是 {@code (user_id, role_id)} 复合键，同时用 {@link ManyToOne} 把角色映射成对象，
 * 这样仓储可以直接写派生查询（{@code countByRoleCode}、{@code existsByIdUserIdAndRoleCode}），
 * 不需要手写 SQL。
 */
@Entity
@Table(name = "sys_user_role")
@Getter
@Setter
@NoArgsConstructor
public class UserRoleEntity {

    @EmbeddedId
    private UserRoleId id;

    /**
     * role_id 已由 {@link UserRoleId} 维护，这里只读，避免同一列被映射两次。
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", referencedColumnName = "id",
            insertable = false, updatable = false)
    private RoleEntity role;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public UserRoleEntity(String userId, String roleId) {
        this.id = new UserRoleId(userId, roleId);
    }

    public UserRoleEntity(String userId, RoleEntity role) {
        this.id = new UserRoleId(userId, role.getId());
        this.role = role;
    }
}

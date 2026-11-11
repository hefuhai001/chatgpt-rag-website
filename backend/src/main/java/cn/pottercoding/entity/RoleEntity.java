package cn.pottercoding.entity;

import cn.pottercoding.model.RoleInfo;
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
 * 角色实体（表 {@code sys_role}）
 */
@Entity
@Table(name = "sys_role")
@Getter
@Setter
@NoArgsConstructor
public class RoleEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    /**
     * 角色编码，大写；判定权限时使用（如 ADMIN）
     */
    @Column(name = "code", length = 32, nullable = false, unique = true)
    private String code;

    @Column(name = "name", length = 64, nullable = false)
    private String name;

    @Column(name = "description", length = 255, nullable = false)
    private String description = "";

    /**
     * 内置角色不允许删除
     */
    @Column(name = "built_in", nullable = false)
    private boolean builtIn;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public RoleInfo toModel(int userCount) {
        return new RoleInfo(id, code, name, description, builtIn, userCount,
                TimeUtil.toIsoString(createdAt));
    }
}

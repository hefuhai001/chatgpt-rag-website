package cn.pottercoding.model;

import java.util.List;

/**
 * 对外暴露的用户信息（不含密码哈希），roles 为角色编码列表（如 ADMIN / USER）
 */
public record UserProfile(
        String id,
        String username,
        String nickname,
        boolean enabled,
        String createdAt,
        String updatedAt,
        List<String> roles
) {

    /**
     * 兼容不带角色的旧调用（测试与内部构造）
     */
    public UserProfile(String id, String username, String nickname, boolean enabled,
                       String createdAt, String updatedAt) {
        this(id, username, nickname, enabled, createdAt, updatedAt, List.of());
    }

    public static UserProfile from(SysUser user) {
        return from(user, List.of());
    }

    public static UserProfile from(SysUser user, List<String> roles) {
        return new UserProfile(user.id(), user.username(), user.nickname(), user.enabled(),
                user.createdAt(), user.updatedAt(), roles == null ? List.of() : List.copyOf(roles));
    }
}

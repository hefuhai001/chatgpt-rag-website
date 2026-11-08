package cn.pottercoding.model;

/**
 * 对外暴露的用户信息（不含密码哈希）
 */
public record UserProfile(
        String id,
        String username,
        String nickname,
        boolean enabled,
        String createdAt,
        String updatedAt
) {

    public static UserProfile from(SysUser user) {
        return new UserProfile(user.id(), user.username(), user.nickname(),
                user.enabled(), user.createdAt(), user.updatedAt());
    }
}

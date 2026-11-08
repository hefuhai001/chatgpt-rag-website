package cn.pottercoding.model;

/**
 * 系统用户（password 字段为 BCrypt 哈希，对外返回时用 {@link UserProfile#from(SysUser)} 脱敏）
 */
public record SysUser(
        String id,
        String username,
        String password,
        String nickname,
        boolean enabled,
        String createdAt,
        String updatedAt
) {
}

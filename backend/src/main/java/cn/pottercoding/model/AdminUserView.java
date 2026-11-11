package cn.pottercoding.model;

import java.util.List;

/**
 * 后台用户列表出参：用户信息 + 已授予的角色编码
 */
public record AdminUserView(
        String id,
        String username,
        String nickname,
        boolean enabled,
        List<String> roles,
        String createdAt,
        String updatedAt
) {
}

package cn.pottercoding.model;

/**
 * 角色出参（后台角色管理页使用）
 *
 * @param userCount 关联用户数，内置角色或新建角色为 0 时也返回 0
 */
public record RoleInfo(
        String id,
        String code,
        String name,
        String description,
        boolean builtIn,
        int userCount,
        String createdAt
) {
}

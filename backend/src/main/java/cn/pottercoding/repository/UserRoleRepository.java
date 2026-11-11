package cn.pottercoding.repository;

import cn.pottercoding.entity.UserRoleEntity;
import cn.pottercoding.entity.UserRoleId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * 用户-角色关联表 {@code sys_user_role}
 */
public interface UserRoleRepository extends JpaRepository<UserRoleEntity, UserRoleId> {

    /**
     * 重新授权前清空旧关联。用批量删除并立即 flush，
     * 否则 Hibernate 会先 insert 再 delete，重新授予同一角色时主键冲突。
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from UserRoleEntity ur where ur.id.userId = :userId")
    int deleteByUserId(@Param("userId") String userId);

    /**
     * 复合主键下派生查询无法识别 roleId，显式写 JPQL
     */
    @Query("select count(ur) from UserRoleEntity ur where ur.id.roleId = :roleId")
    long countByRoleId(@Param("roleId") String roleId);

    /**
     * 某用户拥有的角色编码
     */
    @Query(value = "select r.code from sys_role r"
            + " join sys_user_role ur on ur.role_id = r.id"
            + " where ur.user_id = :userId", nativeQuery = true)
    List<String> findRoleCodesByUserId(@Param("userId") String userId);

    /**
     * 统计某用户是否拥有指定角色编码。
     * <p>
     * 注意必须返回计数而不是 {@code count(1) > 0}：MySQL 的布尔表达式结果是数字，
     * Hibernate 按 boolean 接收会抛 {@code Long cannot be cast to Boolean}。
     */
    @Query(value = "select count(1) from sys_user_role ur"
            + " join sys_role r on r.id = ur.role_id"
            + " where ur.user_id = :userId and r.code = :code", nativeQuery = true)
    long countByUserIdAndRoleCode(@Param("userId") String userId, @Param("code") String code);

    /**
     * 是否还存在拥有该角色编码的用户（用于保证至少一个管理员）
     */
    @Query(value = "select count(1) from sys_user_role ur"
            + " join sys_role r on r.id = ur.role_id"
            + " where r.code = :code", nativeQuery = true)
    long countUsersByRoleCode(@Param("code") String code);

    /**
     * 一次查出所有「用户 ID - 角色编码」对，后台用户列表用，避免逐行查询
     */
    @Query("select ur.id.userId, r.code from UserRoleEntity ur, RoleEntity r where r.id = ur.id.roleId")
    List<Object[]> findAllUserRolePairs();
}

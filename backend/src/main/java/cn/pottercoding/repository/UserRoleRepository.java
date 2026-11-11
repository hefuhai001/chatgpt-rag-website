package cn.pottercoding.repository;

import cn.pottercoding.entity.UserRoleEntity;
import cn.pottercoding.entity.UserRoleId;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 用户-角色关联表 {@code sys_user_role}。
 * <p>
 * 全部使用派生查询（方法名即查询），角色编码通过 {@code role.code} 的对象导航访问。
 */
public interface UserRoleRepository extends JpaRepository<UserRoleEntity, UserRoleId> {

    /**
     * 重新授权前清空该用户的旧关联（派生删除，方法名即查询）
     */
    long deleteByIdUserId(String userId);

    /**
     * 某个角色被多少用户使用
     */
    long countByIdRoleId(String roleId);

    /**
     * 拥有某个角色编码的用户数（用于保证系统至少有一个管理员）
     */
    long countByRoleCode(String code);

    /**
     * 用户是否拥有指定角色编码
     */
    boolean existsByIdUserIdAndRoleCode(String userId, String code);

    /**
     * 某用户的全部角色关联
     */
    List<UserRoleEntity> findAllByIdUserId(String userId);

    /**
     * 一次查出所有用户-角色关联并预取角色，后台用户列表用（避免 N+1）
     */
    @Override
    @EntityGraph(attributePaths = "role")
    List<UserRoleEntity> findAll();
}

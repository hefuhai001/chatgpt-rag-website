package cn.pottercoding.repository;

import cn.pottercoding.entity.RoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 角色表 {@code sys_role}
 */
public interface RoleRepository extends JpaRepository<RoleEntity, String> {

    Optional<RoleEntity> findByCode(String code);

    boolean existsByCode(String code);

    /**
     * 内置角色排前面，其余按编码排序，保证后台列表稳定
     */
    List<RoleEntity> findAllByOrderByBuiltInDescCodeAsc();
}

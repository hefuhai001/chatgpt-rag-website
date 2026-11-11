package cn.pottercoding.repository;

import cn.pottercoding.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 用户表 {@code sys_user}
 */
public interface UserRepository extends JpaRepository<UserEntity, String> {

    Optional<UserEntity> findByUsername(String username);

    boolean existsByUsername(String username);

    /**
     * 最早注册的用户：系统首次初始化时提升为管理员
     */
    Optional<UserEntity> findFirstByOrderByCreatedAtAsc();
}

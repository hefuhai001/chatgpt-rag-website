package cn.pottercoding.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时确保系统里至少有一个管理员。
 * <p>
 * 数据库里已有用户但一个管理员都没有时（例如从没有角色表的旧版本升级上来），
 * 会把最早注册的用户提升为管理员，避免后台无人可进。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private final AdminUserService adminUserService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            adminUserService.bootstrapAdminIfNeeded();
        } catch (RuntimeException e) {
            // 初始化失败不应阻止服务启动，后台可用时再由管理员手工分配角色
            log.warn("管理员初始化检查失败：{}", e.getMessage());
        }
    }
}

package cn.pottercoding.service;

import cn.pottercoding.entity.RoleEntity;
import cn.pottercoding.entity.UserEntity;
import cn.pottercoding.entity.UserRoleEntity;
import cn.pottercoding.model.AdminUserView;
import cn.pottercoding.repository.UserRepository;
import cn.pottercoding.repository.UserRoleRepository;
import cn.pottercoding.utils.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 后台用户管理：列表、启用/禁用、角色分配，以及首次启动的管理员初始化。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;

    private final UserRoleRepository userRoleRepository;

    private final RoleService roleService;

    @Transactional(readOnly = true)
    public List<AdminUserView> list() {
        // 一次查出所有用户-角色关联（@EntityGraph 已预取角色），避免逐用户查询导致 N+1
        Map<String, List<String>> rolesByUser = new HashMap<>();
        for (UserRoleEntity link : userRoleRepository.findAll()) {
            rolesByUser.computeIfAbsent(link.getId().getUserId(), key -> new ArrayList<>())
                    .add(link.getRole().getCode());
        }
        return userRepository.findAll(Sort.by(Sort.Direction.ASC, "createdAt")).stream()
                .map(user -> toView(user, rolesByUser.getOrDefault(user.getId(), List.of())))
                .toList();
    }

    @Transactional
    public AdminUserView setEnabled(String operatorId, String userId, boolean enabled) {
        UserEntity user = requireUser(userId);
        if (!enabled) {
            if (userId.equals(operatorId)) {
                throw new IllegalArgumentException("不能禁用当前登录的账号");
            }
            if (roleService.isAdmin(userId) && isLastAdmin()) {
                throw new IllegalArgumentException("系统至少需要保留一个启用状态的管理员");
            }
        }
        user.setEnabled(enabled);
        return toView(user, roleService.roleCodesOf(userId));
    }

    /**
     * 全量覆盖用户角色（至少保留一个）
     */
    @Transactional
    public AdminUserView assignRoles(String operatorId, String userId, List<String> codes) {
        UserEntity user = requireUser(userId);
        if (codes == null || codes.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一个角色");
        }
        List<String> normalized = codes.stream()
                .map(roleService::normalizeCode)
                .distinct()
                .toList();
        List<RoleEntity> roles = normalized.stream().map(roleService::requireByCode).toList();

        boolean keepsAdmin = normalized.contains(RoleService.ADMIN_CODE);
        if (!keepsAdmin) {
            if (userId.equals(operatorId)) {
                throw new IllegalArgumentException("不能移除自己的管理员角色");
            }
            if (roleService.isAdmin(userId) && isLastAdmin()) {
                throw new IllegalArgumentException("系统至少需要保留一个管理员");
            }
        }

        userRoleRepository.deleteByIdUserId(userId);
        // 先把删除落库，避免个别数据库上 Hibernate 把新行插到旧行删除之前（撞联合主键）
        userRoleRepository.flush();
        userRoleRepository.saveAll(roles.stream()
                .map(role -> new UserRoleEntity(userId, role))
                .toList());
        return toView(user, normalized);
    }

    /**
     * 系统里还没有任何管理员时，把最早注册的用户提升为管理员（只执行一次）。
     * 这样全新部署无需手工改库就能进入后台。
     */
    @Transactional
    public void bootstrapAdminIfNeeded() {
        if (userRoleRepository.countByRoleCode(RoleService.ADMIN_CODE) > 0) {
            return;
        }
        userRepository.findFirstByOrderByCreatedAtAsc().ifPresent(user -> {
            RoleEntity admin = roleService.requireByCode(RoleService.ADMIN_CODE);
            userRoleRepository.save(new UserRoleEntity(user.getId(), admin));
            log.warn("系统未检测到管理员，已将最早注册的用户 [{}] 提升为管理员", user.getUsername());
        });
    }

    /**
     * 调用前已确认该用户是管理员，这里只需判断系统里管理员是否只剩他一个
     */
    private boolean isLastAdmin() {
        return userRoleRepository.countByRoleCode(RoleService.ADMIN_CODE) <= 1;
    }

    private UserEntity requireUser(String userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在：" + userId));
    }

    private AdminUserView toView(UserEntity user, List<String> roles) {
        List<String> sorted = roles.stream()
                .map(code -> code.toUpperCase(Locale.ROOT))
                .sorted()
                .toList();
        return new AdminUserView(user.getId(), user.getUsername(), user.getNickname(), user.isEnabled(),
                sorted, TimeUtil.toIsoString(user.getCreatedAt()), TimeUtil.toIsoString(user.getUpdatedAt()));
    }
}

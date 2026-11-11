package cn.pottercoding.service;

import cn.pottercoding.entity.RoleEntity;
import cn.pottercoding.entity.UserEntity;
import cn.pottercoding.entity.UserRoleEntity;
import cn.pottercoding.model.SysUser;
import cn.pottercoding.model.UserProfile;
import cn.pottercoding.repository.RoleRepository;
import cn.pottercoding.repository.UserRepository;
import cn.pottercoding.repository.UserRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 用户注册 / 登录。
 * <p>
 * 注册时自动授予角色：系统里的第一个用户是管理员（ADMIN），其余为普通用户（USER）。
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private static final PasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();

    private static final int USERNAME_MIN_LENGTH = 3;
    private static final int USERNAME_MAX_LENGTH = 64;
    private static final int PASSWORD_MIN_LENGTH = 6;

    private final UserRepository userRepository;

    private final RoleRepository roleRepository;

    private final UserRoleRepository userRoleRepository;

    @Transactional
    public UserProfile register(String username, String rawPassword, String nickname) {
        String name = requireText(username, "用户名不能为空").trim();
        if (name.length() < USERNAME_MIN_LENGTH || name.length() > USERNAME_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "用户名长度需在 " + USERNAME_MIN_LENGTH + "~" + USERNAME_MAX_LENGTH + " 个字符之间");
        }
        String password = requireText(rawPassword, "密码不能为空");
        if (password.length() < PASSWORD_MIN_LENGTH) {
            throw new IllegalArgumentException("密码长度不能少于 " + PASSWORD_MIN_LENGTH + " 位");
        }
        if (userRepository.existsByUsername(name)) {
            throw new IllegalArgumentException("用户名已存在：" + name);
        }

        String nicknameValue = nickname == null || nickname.isBlank() ? name : nickname.trim();
        SysUser user = new SysUser(
                UUID.randomUUID().toString(),
                name,
                PASSWORD_ENCODER.encode(password),
                nicknameValue,
                true,
                null,
                null);
        // saveAndFlush：让 @CreationTimestamp 生成的创建时间在返回前就回填到实体
        UserEntity saved = userRepository.saveAndFlush(UserEntity.from(user));

        // 系统里的第一个用户自动成为管理员，其余为普通用户
        String roleCode = userRepository.count() <= 1 ? RoleService.ADMIN_CODE : RoleService.USER_CODE;
        roleRepository.findByCode(roleCode).ifPresent((RoleEntity role) ->
                userRoleRepository.save(new UserRoleEntity(saved.getId(), role)));

        return UserProfile.from(saved.toModel(), List.of(roleCode));
    }

    @Transactional(readOnly = true)
    public UserProfile login(String username, String rawPassword) {
        String name = requireText(username, "用户名不能为空").trim();
        String password = requireText(rawPassword, "密码不能为空");

        SysUser user = userRepository.findByUsername(name)
                .map(UserEntity::toModel)
                .orElseThrow(() -> new IllegalArgumentException("用户名或密码错误"));
        if (!user.enabled()) {
            throw new IllegalArgumentException("账号已被禁用");
        }
        if (!PASSWORD_ENCODER.matches(password, user.password())) {
            throw new IllegalArgumentException("用户名或密码错误");
        }
        return UserProfile.from(user, roleCodesOf(user.id()));
    }

    @Transactional(readOnly = true)
    public UserProfile get(String id) {
        return userRepository.findById(id)
                .map(UserEntity::toModel)
                .map(user -> UserProfile.from(user, roleCodesOf(user.id())))
                .orElseThrow(() -> new IllegalArgumentException("用户不存在：" + id));
    }

    /**
     * 用户的角色编码，按编码排序保证输出稳定
     */
    private List<String> roleCodesOf(String userId) {
        return userRoleRepository.findAllByIdUserId(userId).stream()
                .map(link -> link.getRole().getCode())
                .sorted()
                .toList();
    }

    /**
     * 会话/消息归属校验用：用户必须存在
     */
    @Transactional(readOnly = true)
    public SysUser requireUser(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("用户 ID 不能为空");
        }
        return userRepository.findById(id)
                .map(UserEntity::toModel)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在：" + id));
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }
}

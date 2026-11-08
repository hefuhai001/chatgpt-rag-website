package cn.pottercoding.service;

import cn.pottercoding.model.SysUser;
import cn.pottercoding.model.UserProfile;
import cn.pottercoding.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * 用户注册 / 登录（演示用：不做 token 鉴权，登录成功直接返回用户信息）
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private static final PasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();

    private static final int USERNAME_MIN_LENGTH = 3;
    private static final int USERNAME_MAX_LENGTH = 64;
    private static final int PASSWORD_MIN_LENGTH = 6;

    private final UserRepository userRepository;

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
        userRepository.insert(user);
        return userRepository.findById(user.id()).map(UserProfile::from)
                .orElseGet(() -> UserProfile.from(user));
    }

    public UserProfile login(String username, String rawPassword) {
        String name = requireText(username, "用户名不能为空").trim();
        String password = requireText(rawPassword, "密码不能为空");

        SysUser user = userRepository.findByUsername(name)
                .orElseThrow(() -> new IllegalArgumentException("用户名或密码错误"));
        if (!user.enabled()) {
            throw new IllegalArgumentException("账号已被禁用");
        }
        if (!PASSWORD_ENCODER.matches(password, user.password())) {
            throw new IllegalArgumentException("用户名或密码错误");
        }
        return UserProfile.from(user);
    }

    public UserProfile get(String id) {
        return userRepository.findById(id)
                .map(UserProfile::from)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在：" + id));
    }

    /**
     * 会话/消息归属校验用：用户必须存在
     */
    public SysUser requireUser(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在：" + id));
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }
}

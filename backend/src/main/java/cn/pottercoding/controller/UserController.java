package cn.pottercoding.controller;

import cn.pottercoding.auth.AuthInterceptor;
import cn.pottercoding.auth.CurrentUserId;
import cn.pottercoding.auth.TokenStore;
import cn.pottercoding.model.AuthResult;
import cn.pottercoding.model.UserProfile;
import cn.pottercoding.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 用户注册 / 登录 / 退出。
 * 登录与注册成功会签发令牌，后续请求需携带 Authorization: Bearer &lt;token&gt;。
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    private final TokenStore tokenStore;

    /**
     * 注册：{"username": "...", "password": "...", "nickname": "可选"}，成功即登录
     */
    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody Map<String, Object> body) {
        try {
            UserProfile profile = userService.register(
                    asText(body.get("username")),
                    asText(body.get("password")),
                    asText(body.get("nickname")));
            return ResponseEntity.ok(issue(profile));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * 登录：{"username": "...", "password": "..."}
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, Object> body) {
        try {
            return ResponseEntity.ok(issue(userService.login(
                    asText(body.get("username")),
                    asText(body.get("password")))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * 当前登录用户信息（替代原来的 GET /api/users/{id}，避免任意查询他人资料）
     */
    @GetMapping("/me")
    public ResponseEntity<?> me(@CurrentUserId String userId) {
        try {
            return ResponseEntity.ok(userService.get(userId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * 退出登录：让当前令牌立即失效
     */
    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest request) {
        tokenStore.revoke(AuthInterceptor.bearerToken(request));
        return ResponseEntity.ok(Map.of("message", "已退出登录"));
    }

    private AuthResult issue(UserProfile profile) {
        return new AuthResult(tokenStore.issue(profile.id()), profile);
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }
}

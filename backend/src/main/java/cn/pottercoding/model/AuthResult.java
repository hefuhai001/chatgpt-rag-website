package cn.pottercoding.model;

/**
 * 登录 / 注册结果：令牌 + 用户信息
 */
public record AuthResult(String token, UserProfile user) {
}

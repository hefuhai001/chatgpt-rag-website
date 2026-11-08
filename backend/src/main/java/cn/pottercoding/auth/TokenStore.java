package cn.pottercoding.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录令牌存储（演示级实现：单机内存，重启后全部失效）。
 * <p>
 * 生产环境应换成无状态 JWT 或 Redis 等共享存储，否则多实例部署时 A 实例签发的
 * token 在 B 实例上无法识别。
 */
@Component
public class TokenStore {

    private static final int TOKEN_BYTES = 32;

    private final SecureRandom random = new SecureRandom();

    /** token -> 归属用户与过期时间 */
    private final Map<String, TokenInfo> tokens = new ConcurrentHashMap<>();

    /** 令牌有效期（分钟），默认 12 小时 */
    private final long ttlMillis;

    public TokenStore(@Value("${auth.token-ttl-minutes:720}") long ttlMinutes) {
        this.ttlMillis = Duration.ofMinutes(ttlMinutes).toMillis();
    }

    /**
     * 为用户签发一个新令牌
     */
    public String issue(String userId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.put(token, new TokenInfo(userId, System.currentTimeMillis() + ttlMillis));
        return token;
    }

    /**
     * 解析令牌对应的用户；不存在或已过期返回 empty
     */
    public Optional<String> resolve(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        TokenInfo info = tokens.get(token);
        if (info == null) {
            return Optional.empty();
        }
        if (info.expiresAt() <= System.currentTimeMillis()) {
            tokens.remove(token);
            return Optional.empty();
        }
        return Optional.of(info.userId());
    }

    /**
     * 主动失效某个令牌（退出登录）
     */
    public void revoke(String token) {
        if (token != null) {
            tokens.remove(token);
        }
    }

    private record TokenInfo(String userId, long expiresAt) {
    }
}

package cn.pottercoding.auth;

import cn.pottercoding.controller.UserController;
import cn.pottercoding.model.UserProfile;
import cn.pottercoding.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 校验令牌鉴权链路：缺失 / 伪造 / 过期令牌一律 401，有效令牌才能拿到用户数据。
 */
class AuthInterceptorTest {

    private final UserService userService = mock(UserService.class);

    private final TokenStore tokenStore = new TokenStore(720);

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new UserController(userService, tokenStore))
                .addInterceptors(new AuthInterceptor(tokenStore))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .build();
    }

    @Test
    void rejectsRequestWithoutToken() throws Exception {
        mockMvc.perform(get("/api/users/me").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("未登录或登录已过期，请重新登录"));
    }

    @Test
    void rejectsForgedToken() throws Exception {
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer forged-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsMalformedAuthorizationHeader() throws Exception {
        String token = tokenStore.issue("u-1");

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void acceptsValidTokenAndInjectsUserId() throws Exception {
        String token = tokenStore.issue("u-1");
        when(userService.get("u-1")).thenReturn(new UserProfile("u-1", "alice", "爱丽丝", true, "", ""));

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("u-1"));
    }

    @Test
    void revokeInvalidatesToken() throws Exception {
        String token = tokenStore.issue("u-1");
        tokenStore.revoke(token);

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        TokenStore expiring = new TokenStore(0);
        String token = expiring.issue("u-1");

        MockMvc expiringMvc = MockMvcBuilders.standaloneSetup(new UserController(userService, expiring))
                .addInterceptors(new AuthInterceptor(expiring))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .build();

        expiringMvc.perform(post("/api/users/logout")
                        .header("Authorization", "Bearer " + token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }
}

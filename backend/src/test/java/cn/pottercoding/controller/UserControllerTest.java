package cn.pottercoding.controller;

import cn.pottercoding.auth.AuthInterceptor;
import cn.pottercoding.auth.CurrentUserIdArgumentResolver;
import cn.pottercoding.auth.TokenStore;
import cn.pottercoding.model.UserProfile;
import cn.pottercoding.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerTest {

    private final UserService userService = mock(UserService.class);

    private final TokenStore tokenStore = new TokenStore(720);

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new UserController(userService, tokenStore))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void register_returnsTokenAndProfile() throws Exception {
        when(userService.register("alice", "123456", "爱丽丝"))
                .thenReturn(profile("u-1", "alice", "爱丽丝"));

        mockMvc.perform(post("/api/users/register")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice","password":"123456","nickname":"爱丽丝"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.id").value("u-1"))
                .andExpect(jsonPath("$.user.username").value("alice"))
                .andExpect(jsonPath("$.user.nickname").value("爱丽丝"))
                .andExpect(jsonPath("$.user.password").doesNotExist());
    }

    @Test
    void register_returnsBadRequestOnValidationError() throws Exception {
        when(userService.register(any(), any(), any()))
                .thenThrow(new IllegalArgumentException("用户名已存在：alice"));

        mockMvc.perform(post("/api/users/register")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice","password":"123456"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("用户名已存在：alice"));
    }

    @Test
    void login_returnsUsableToken() throws Exception {
        when(userService.login("alice", "123456")).thenReturn(profile("u-1", "alice", "爱丽丝"));

        String body = mockMvc.perform(post("/api/users/login")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice","password":"123456"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("alice"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String token = body.replaceAll(".*\"token\"\\s*:\\s*\"([^\"]+)\".*", "$1");
        assertThat(tokenStore.resolve(token)).contains("u-1");
    }

    @Test
    void login_returnsBadRequestOnWrongPassword() throws Exception {
        when(userService.login(any(), any()))
                .thenThrow(new IllegalArgumentException("用户名或密码错误"));

        mockMvc.perform(post("/api/users/login")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice","password":"wrong"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    void me_returnsCurrentUserFromToken() throws Exception {
        when(userService.get("u-1")).thenReturn(profile("u-1", "alice", "爱丽丝"));

        mockMvc.perform(get("/api/users/me")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("u-1"));
    }

    @Test
    void logout_revokesToken() throws Exception {
        String token = tokenStore.issue("u-1");

        mockMvc.perform(post("/api/users/logout")
                        .header("Authorization", "Bearer " + token)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("已退出登录"));

        assertThat(tokenStore.resolve(token)).isEmpty();
    }

    private static UserProfile profile(String id, String username, String nickname) {
        return new UserProfile(id, username, nickname, true,
                "2026-11-08T22:57:55.360+08:00", "2026-11-08T22:57:55.360+08:00");
    }
}

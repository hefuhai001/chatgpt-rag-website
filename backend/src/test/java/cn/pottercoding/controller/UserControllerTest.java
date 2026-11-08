package cn.pottercoding.controller;

import cn.pottercoding.model.UserProfile;
import cn.pottercoding.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerTest {

    private final UserService userService = mock(UserService.class);

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new UserController(userService)).build();
    }

    @Test
    void register_returnsProfile() throws Exception {
        when(userService.register("alice", "123456", "爱丽丝"))
                .thenReturn(profile("u-1", "alice", "爱丽丝"));

        mockMvc.perform(post("/api/users/register")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice","password":"123456","nickname":"爱丽丝"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("u-1"))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.nickname").value("爱丽丝"))
                .andExpect(jsonPath("$.password").doesNotExist());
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
    void login_returnsProfile() throws Exception {
        when(userService.login("alice", "123456")).thenReturn(profile("u-1", "alice", "爱丽丝"));

        mockMvc.perform(post("/api/users/login")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice","password":"123456"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"));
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
    void get_returnsBadRequestWhenMissing() throws Exception {
        when(userService.get("missing"))
                .thenThrow(new IllegalArgumentException("用户不存在：missing"));

        mockMvc.perform(get("/api/users/missing").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("用户不存在：missing"));
    }

    private static UserProfile profile(String id, String username, String nickname) {
        return new UserProfile(id, username, nickname, true,
                "2026-11-08T22:57:55.360+08:00", "2026-11-08T22:57:55.360+08:00");
    }
}

package cn.pottercoding.controller;

import cn.pottercoding.auth.AuthInterceptor;
import cn.pottercoding.auth.CurrentUserIdArgumentResolver;
import cn.pottercoding.model.ChatMessage;
import cn.pottercoding.model.ChatSession;
import cn.pottercoding.service.ChatHistoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ChatSessionControllerTest {

    private final ChatHistoryService chatHistoryService = mock(ChatHistoryService.class);

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ChatSessionController(chatHistoryService))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void create_usesUserIdFromToken() throws Exception {
        when(chatHistoryService.createSession("u-1", "保修咨询")).thenReturn(session("s-1", "保修咨询", 0));

        mockMvc.perform(post("/api/sessions")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"someone-else","title":"保修咨询"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("s-1"))
                .andExpect(jsonPath("$.title").value("保修咨询"));

        // 请求体里的 userId 被忽略，只认令牌解析出的用户
        verify(chatHistoryService).createSession("u-1", "保修咨询");
    }

    @Test
    void create_returnsBadRequestWhenUserMissing() throws Exception {
        when(chatHistoryService.createSession(any(), any()))
                .thenThrow(new IllegalArgumentException("用户不存在：u-x"));

        mockMvc.perform(post("/api/sessions")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-x")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("用户不存在：u-x"));
    }

    @Test
    void list_returnsSessionsOfCurrentUser() throws Exception {
        when(chatHistoryService.listSessions("u-1"))
                .thenReturn(List.of(session("s-1", "会话一", 2)));

        mockMvc.perform(get("/api/sessions")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("s-1"))
                .andExpect(jsonPath("$[0].messageCount").value(2));
    }

    @Test
    void messages_returnsHistory() throws Exception {
        when(chatHistoryService.listMessages("s-1", "u-1")).thenReturn(List.of(
                new ChatMessage("m-1", "s-1", "u-1", "user", "如何退款？", null,
                        "2026-11-08T22:57:55.360+08:00"),
                new ChatMessage("m-2", "s-1", "u-1", "assistant", "在订单页申请。", "[\"片段\"]",
                        "2026-11-08T22:57:56.360+08:00")));

        mockMvc.perform(get("/api/sessions/s-1/messages")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("user"))
                .andExpect(jsonPath("$[1].role").value("assistant"))
                .andExpect(jsonPath("$[1].refs").value("[\"片段\"]"));
    }

    @Test
    void messages_returnsBadRequestWhenSessionMissing() throws Exception {
        when(chatHistoryService.listMessages("missing", "u-1"))
                .thenThrow(new IllegalArgumentException("会话不存在：missing"));

        mockMvc.perform(get("/api/sessions/missing/messages")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("会话不存在：missing"));
    }

    @Test
    void messages_returnsBadRequestWhenSessionBelongsToAnotherUser() throws Exception {
        when(chatHistoryService.listMessages("s-9", "u-2"))
                .thenThrow(new IllegalArgumentException("无权访问该会话"));

        mockMvc.perform(get("/api/sessions/s-9/messages")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-2")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("无权访问该会话"));
    }

    @Test
    void delete_returnsOk() throws Exception {
        mockMvc.perform(delete("/api/sessions/s-1")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("已删除"));

        verify(chatHistoryService).deleteSession("s-1", "u-1");
    }

    @Test
    void delete_returnsBadRequestWhenSessionMissing() throws Exception {
        org.mockito.Mockito.doThrow(new IllegalArgumentException("会话不存在：missing"))
                .when(chatHistoryService).deleteSession(eq("missing"), any());

        mockMvc.perform(delete("/api/sessions/missing")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("会话不存在：missing"));
    }

    private static ChatSession session(String id, String title, int messageCount) {
        return new ChatSession(id, "u-1", title, messageCount,
                "2026-11-08T22:57:55.360+08:00", "2026-11-08T22:57:55.360+08:00");
    }
}

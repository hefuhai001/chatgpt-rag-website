package cn.pottercoding.controller;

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
        mockMvc = MockMvcBuilders.standaloneSetup(new ChatSessionController(chatHistoryService)).build();
    }

    @Test
    void create_returnsSession() throws Exception {
        when(chatHistoryService.createSession("u-1", "保修咨询")).thenReturn(session("s-1", "保修咨询", 0));

        mockMvc.perform(post("/api/sessions")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"u-1","title":"保修咨询"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("s-1"))
                .andExpect(jsonPath("$.title").value("保修咨询"));
    }

    @Test
    void create_returnsBadRequestWhenUserMissing() throws Exception {
        when(chatHistoryService.createSession(any(), any()))
                .thenThrow(new IllegalArgumentException("用户不存在：u-x"));

        mockMvc.perform(post("/api/sessions")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"u-x"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("用户不存在：u-x"));
    }

    @Test
    void list_returnsSessions() throws Exception {
        when(chatHistoryService.listSessions("u-1"))
                .thenReturn(List.of(session("s-1", "会话一", 2)));

        mockMvc.perform(get("/api/sessions").param("userId", "u-1").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("s-1"))
                .andExpect(jsonPath("$[0].messageCount").value(2));
    }

    @Test
    void messages_returnsHistory() throws Exception {
        when(chatHistoryService.listMessages("s-1")).thenReturn(List.of(
                new ChatMessage("m-1", "s-1", "u-1", "user", "如何退款？", null,
                        "2026-11-08T22:57:55.360+08:00"),
                new ChatMessage("m-2", "s-1", "u-1", "assistant", "在订单页申请。", "[\"片段\"]",
                        "2026-11-08T22:57:56.360+08:00")));

        mockMvc.perform(get("/api/sessions/s-1/messages").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("user"))
                .andExpect(jsonPath("$[1].role").value("assistant"))
                .andExpect(jsonPath("$[1].refs").value("[\"片段\"]"));
    }

    @Test
    void messages_returnsBadRequestWhenSessionMissing() throws Exception {
        when(chatHistoryService.listMessages("missing"))
                .thenThrow(new IllegalArgumentException("会话不存在：missing"));

        mockMvc.perform(get("/api/sessions/missing/messages").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("会话不存在：missing"));
    }

    @Test
    void delete_returnsOk() throws Exception {
        mockMvc.perform(delete("/api/sessions/s-1").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("已删除"));

        verify(chatHistoryService).deleteSession("s-1");
    }

    @Test
    void delete_returnsBadRequestWhenSessionMissing() throws Exception {
        org.mockito.Mockito.doThrow(new IllegalArgumentException("会话不存在：missing"))
                .when(chatHistoryService).deleteSession("missing");

        mockMvc.perform(delete("/api/sessions/missing").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("会话不存在：missing"));
    }

    private static ChatSession session(String id, String title, int messageCount) {
        return new ChatSession(id, "u-1", title, messageCount,
                "2026-11-08T22:57:55.360+08:00", "2026-11-08T22:57:55.360+08:00");
    }
}

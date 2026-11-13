package cn.pottercoding.controller;

import cn.pottercoding.auth.AuthInterceptor;
import cn.pottercoding.auth.CurrentUserIdArgumentResolver;
import cn.pottercoding.model.RagAnswer;
import cn.pottercoding.model.RagRef;
import cn.pottercoding.service.RagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RagControllerTest {

    private final RagService ragService = mock(RagService.class);

    private MockMvc mockMvc;

    private ThreadPoolTaskExecutor executor;

    @BeforeEach
    void setUp() {
        executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.initialize();
        mockMvc = MockMvcBuilders.standaloneSetup(new RagController(ragService, executor))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void chatStream_emitsStartDeltaAndDoneEvents() throws Exception {
        when(ragService.chatStream(anyString(), any(), any(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(4);
            onDelta.accept("你好");
            onDelta.accept("，世界");
            return new RagAnswer("你好，世界",
                    List.of(new RagRef("保修政策.pdf", 0.91, "片段A")));
        });

        String body = performStream("""
                {"question":"你好","sessionId":"s-1","kbIds":["kb-1","kb-2"]}
                """);

        assertThat(body)
                .contains("event:start")
                .contains("event:delta")
                .contains("\"content\":\"你好\"")
                .contains("\"content\":\"，世界\"")
                .contains("event:done")
                .contains("\"refsCount\":1")
                .contains("\"source\":\"保修政策.pdf\"")
                .contains("\"score\":0.91");

        // 用户身份来自令牌，不能被请求体伪造；kbIds 原样透传给服务层
        verify(ragService).chatStream(eq("你好"), eq("s-1"), eq("u-1"),
                eq(List.of("kb-1", "kb-2")), any());
    }

    @Test
    void chatStream_emitsErrorEventWhenGenerationFails() throws Exception {
        when(ragService.chatStream(anyString(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("向量化服务不可用"));

        String body = performStream("""
                {"question":"你好"}
                """);

        assertThat(body).contains("event:error").contains("向量化服务不可用");
    }

    @Test
    void chatStream_rejectsBlankQuestion() throws Exception {
        mockMvc.perform(post("/api/rag/chat/stream")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    private String performStream(String json) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/rag/chat/stream")
                        .requestAttr(AuthInterceptor.USER_ID_ATTRIBUTE, "u-1")
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(request().asyncStarted())
                .andReturn();

        return mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }
}

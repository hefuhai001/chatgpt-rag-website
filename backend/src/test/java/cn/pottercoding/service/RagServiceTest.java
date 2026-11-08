package cn.pottercoding.service;

import cn.pottercoding.client.ChatClient;
import cn.pottercoding.client.EmbeddingClient;
import cn.pottercoding.model.ChatSession;
import cn.pottercoding.model.RagAnswer;
import cn.pottercoding.utils.MilvusUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    @Mock
    private ChatClient chatClient;

    @Mock
    private EmbeddingClient embeddingClient;

    @Mock
    private MilvusUtil milvusUtil;

    @Mock
    private DocumentRegistry documentRegistry;

    @Mock
    private ChatHistoryService chatHistoryService;

    private RagService ragService;

    @BeforeEach
    void setUp() {
        ragService = new RagService(chatClient, embeddingClient, milvusUtil,
                documentRegistry, chatHistoryService);
    }

    @Test
    void ask_usesRetrievedContextAndReturnsRefs() throws Exception {
        when(embeddingClient.embed("保修期多久？")).thenReturn(List.of(0.1f, 0.2f));
        when(milvusUtil.searchSimilarText(any())).thenReturn(List.of("保修期为一年"));
        when(chatClient.chat(anyString())).thenReturn("保修期为一年。");

        RagAnswer answer = ragService.ask("保修期多久？");

        assertThat(answer.answer()).isEqualTo("保修期为一年。");
        assertThat(answer.refs()).containsExactly("保修期为一年");

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(chatClient).chat(prompt.capture());
        assertThat(prompt.getValue())
                .contains("保修期为一年")
                .contains("保修期多久？");
    }

    @Test
    void ragChat_returnsAnswerTextOnly() throws Exception {
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1f));
        when(milvusUtil.searchSimilarText(any())).thenReturn(List.of("片段"));
        when(chatClient.chat(anyString())).thenReturn("答案");

        assertThat(ragService.ragChat("问题")).isEqualTo("答案");
        verify(chatHistoryService, never()).appendMessage(any(), any(), any(), any(), any());
    }

    @Test
    void chat_withoutSessionId_skipsHistory() throws Exception {
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1f));
        when(milvusUtil.searchSimilarText(any())).thenReturn(List.of("片段"));
        when(chatClient.chat(anyString())).thenReturn("答案");

        RagAnswer answer = ragService.chat("问题", "  ", null);

        assertThat(answer.answer()).isEqualTo("答案");
        verify(chatHistoryService, never()).requireSession(anyString());
        verify(chatHistoryService, never()).appendMessage(any(), any(), any(), any(), any());
    }

    @Test
    void chat_withSessionId_persistsQuestionThenAnswer() throws Exception {
        ChatSession session = new ChatSession("s-1", "u-1", "标题", 0, null, null);
        when(chatHistoryService.requireSession("s-1")).thenReturn(session);
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1f));
        when(milvusUtil.searchSimilarText(any())).thenReturn(List.of("文档片段"));
        when(chatClient.chat(anyString())).thenReturn("这是回答");

        RagAnswer answer = ragService.chat("如何退款？", "s-1", "u-1");

        assertThat(answer.answer()).isEqualTo("这是回答");

        InOrder order = inOrder(chatHistoryService);
        order.verify(chatHistoryService).appendMessage(
                eq("s-1"), eq("u-1"), eq(ChatHistoryService.ROLE_USER), eq("如何退款？"), isNull());
        ArgumentCaptor<String> refs = ArgumentCaptor.forClass(String.class);
        order.verify(chatHistoryService).appendMessage(
                eq("s-1"), eq("u-1"), eq(ChatHistoryService.ROLE_ASSISTANT), eq("这是回答"), refs.capture());
        assertThat(refs.getValue()).isEqualTo("[\"文档片段\"]");
    }

    @Test
    void chat_rejectsSessionOfAnotherUser() throws Exception {
        when(chatHistoryService.requireSession("s-1"))
                .thenReturn(new ChatSession("s-1", "owner", "标题", 0, null, null));

        assertThatThrownBy(() -> ragService.chat("问题", "s-1", "intruder"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("无权访问");
        verify(embeddingClient, never()).embed(anyString());
    }

    @Test
    void chat_rejectsBlankQuestion() {
        assertThatThrownBy(() -> ragService.chat("   ", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("问题不能为空");
    }
}

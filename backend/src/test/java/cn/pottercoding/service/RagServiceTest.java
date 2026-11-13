package cn.pottercoding.service;

import cn.pottercoding.client.ChatClient;
import cn.pottercoding.client.EmbeddingClient;
import cn.pottercoding.model.ChatSession;
import cn.pottercoding.model.KnowledgeBase;
import cn.pottercoding.model.RagAnswer;
import cn.pottercoding.model.RagRef;
import cn.pottercoding.service.chunk.ChunkingService;
import cn.pottercoding.utils.MilvusUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    private static final String KB_ID = "kb-1";

    private static final KnowledgeBase KB = new KnowledgeBase(
            KB_ID, "默认知识库", "pdf_rag_collection", "text-embedding-v4", 1024, "", 3, "", null);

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

    @Mock
    private KbService kbService;

    @Mock
    private ChunkingService chunkingService;

    private RagService ragService;

    @BeforeEach
    void setUp() {
        ragService = new RagService(chatClient, embeddingClient, milvusUtil,
                documentRegistry, chatHistoryService, kbService, chunkingService);
        // 默认知识库解析（多数用例都会走）
        lenient().when(kbService.defaultKbId()).thenReturn(KB_ID);
        lenient().when(kbService.require(anyString())).thenReturn(KB);
    }

    /** 让 chatClient.stream 依次回调给定的增量片段 */
    private void stubStream(String... deltas) {
        doAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(1);
            for (String delta : deltas) {
                onDelta.accept(delta);
            }
            return null;
        }).when(chatClient).stream(anyString(), any());
    }

    @Test
    void ask_usesRetrievedContextAndReturnsRefs() throws Exception {
        when(embeddingClient.embed("保修期多久？", KB.embeddingModel(), KB.vectorDim()))
                .thenReturn(List.of(0.1f, 0.2f));
        when(milvusUtil.search(eq(KB.collectionName()), any()))
                .thenReturn(List.of(new RagRef("保修政策.pdf", 0.87, "保修期为一年")));
        stubStream("保修期", "为一年。");

        RagAnswer answer = ragService.ask("保修期多久？");

        assertThat(answer.answer()).isEqualTo("保修期为一年。");
        assertThat(answer.refs()).extracting(RagRef::source).containsExactly("保修政策.pdf");
        assertThat(answer.refs()).extracting(RagRef::score).containsExactly(0.87);
        assertThat(answer.refs()).extracting(RagRef::text).containsExactly("保修期为一年");

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(chatClient).stream(prompt.capture(), any());
        assertThat(prompt.getValue())
                .contains("保修期为一年")
                .contains("保修期多久？");
    }

    @Test
    void ask_tellsModelWhenNothingRelevantWasRetrieved() throws Exception {
        when(embeddingClient.embed(anyString(), anyString(), anyInt())).thenReturn(List.of(0.1f));
        when(milvusUtil.search(anyString(), any())).thenReturn(List.of());
        stubStream("抱歉，知识库中没有相关内容。");

        RagAnswer answer = ragService.ask("公司股票代码？");

        assertThat(answer.refs()).isEmpty();

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(chatClient).stream(prompt.capture(), any());
        assertThat(prompt.getValue()).contains("没有检索到与问题相关的内容");
    }

    @Test
    void askStream_pushesEachDeltaToConsumer() throws Exception {
        when(embeddingClient.embed(anyString(), anyString(), anyInt())).thenReturn(List.of(0.1f));
        when(milvusUtil.search(anyString(), any()))
                .thenReturn(List.of(new RagRef("服务条款.pdf", 0.66, "片段")));
        stubStream("第一段", "第二段");

        List<String> received = new ArrayList<>();
        List<RagRef> refs = ragService.askStream("问题", received::add);

        assertThat(received).containsExactly("第一段", "第二段");
        assertThat(refs).extracting(RagRef::text).containsExactly("片段");
    }

    @Test
    void searchAcross_searchesEverySelectedKnowledgeBaseAndMergesByScore() {
        KnowledgeBase second = new KnowledgeBase(
                "kb-2", "产品手册", "kb_2", KB.embeddingModel(), 1024, "", 2, "", null);
        when(kbService.require("kb-2")).thenReturn(second);
        when(embeddingClient.embed(anyString(), anyString(), anyInt())).thenReturn(List.of(0.1f));
        when(milvusUtil.search(eq(KB.collectionName()), any()))
                .thenReturn(List.of(new RagRef("a.pdf", 0.6, "低分片段")));
        when(milvusUtil.search(eq(second.collectionName()), any()))
                .thenReturn(List.of(new RagRef("b.pdf", 0.9, "高分片段")));

        List<RagRef> refs = ragService.searchAcross(List.of(KB_ID, "kb-2"), "问题");

        // 同模型只向量化一次，结果按相似度全局降序
        verify(embeddingClient, times(1)).embed(anyString(), anyString(), anyInt());
        verify(kbService).ensureReady(second);
        assertThat(refs).extracting(RagRef::text).containsExactly("高分片段", "低分片段");
    }

    @Test
    void searchAcross_skipsEmptyKnowledgeBaseWithoutEmbedding() {
        KnowledgeBase empty = new KnowledgeBase(
                "kb-empty", "空库", "kb_empty", "text-embedding-v4", 1024, "", 0, "", null);
        when(kbService.require("kb-empty")).thenReturn(empty);

        assertThat(ragService.searchAcross(List.of("kb-empty"), "问题")).isEmpty();
        verify(embeddingClient, never()).embed(anyString(), anyString(), anyInt());
    }

    @Test
    void ragChat_returnsAnswerTextOnly() throws Exception {
        when(embeddingClient.embed(anyString(), anyString(), anyInt())).thenReturn(List.of(0.1f));
        when(milvusUtil.search(anyString(), any()))
                .thenReturn(List.of(new RagRef("服务条款.pdf", 0.66, "片段")));
        stubStream("答案");

        assertThat(ragService.ragChat("问题")).isEqualTo("答案");
        verify(chatHistoryService, never()).appendMessage(any(), any(), any(), any(), any());
    }

    @Test
    void chat_withoutSessionId_skipsHistory() throws Exception {
        when(embeddingClient.embed(anyString(), anyString(), anyInt())).thenReturn(List.of(0.1f));
        when(milvusUtil.search(anyString(), any()))
                .thenReturn(List.of(new RagRef("服务条款.pdf", 0.66, "片段")));
        stubStream("答案");

        RagAnswer answer = ragService.chat("问题", "  ", null);

        assertThat(answer.answer()).isEqualTo("答案");
        verify(chatHistoryService, never()).requireSession(anyString());
        verify(chatHistoryService, never()).appendMessage(any(), any(), any(), any(), any());
    }

    @Test
    void chat_withSessionId_persistsQuestionThenAnswer() throws Exception {
        ChatSession session = new ChatSession("s-1", "u-1", "标题", 0, null, null);
        when(chatHistoryService.requireSession("s-1")).thenReturn(session);
        when(embeddingClient.embed(anyString(), anyString(), anyInt())).thenReturn(List.of(0.1f));
        when(milvusUtil.search(anyString(), any()))
                .thenReturn(List.of(new RagRef("退款说明.pdf", 0.72, "文档片段")));
        stubStream("这是回答");

        RagAnswer answer = ragService.chat("如何退款？", "s-1", "u-1");

        assertThat(answer.answer()).isEqualTo("这是回答");

        InOrder order = inOrder(chatHistoryService);
        order.verify(chatHistoryService).appendMessage(
                eq("s-1"), eq("u-1"), eq(ChatHistoryService.ROLE_USER), eq("如何退款？"), isNull());
        ArgumentCaptor<String> refs = ArgumentCaptor.forClass(String.class);
        order.verify(chatHistoryService).appendMessage(
                eq("s-1"), eq("u-1"), eq(ChatHistoryService.ROLE_ASSISTANT), eq("这是回答"), refs.capture());
        assertThat(refs.getValue())
                .isEqualTo("[{\"source\":\"退款说明.pdf\",\"score\":0.72,\"text\":\"文档片段\"}]");
    }

    @Test
    void chatStream_persistsOnlyAfterStreamCompletes() throws Exception {
        ChatSession session = new ChatSession("s-1", "u-1", "标题", 0, null, null);
        when(chatHistoryService.requireSession("s-1")).thenReturn(session);
        when(embeddingClient.embed(anyString(), anyString(), anyInt())).thenReturn(List.of(0.1f));
        when(milvusUtil.search(anyString(), any()))
                .thenReturn(List.of(new RagRef("退款说明.pdf", 0.72, "文档片段")));

        List<String> received = new ArrayList<>();
        doAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(1);
            onDelta.accept("流式");
            // 流未结束前不应落库回答
            verify(chatHistoryService, never()).appendMessage(
                    any(), any(), eq(ChatHistoryService.ROLE_ASSISTANT), any(), any());
            onDelta.accept("回答");
            return null;
        }).when(chatClient).stream(anyString(), any());

        RagAnswer answer = ragService.chatStream("问题", "s-1", "u-1", received::add);

        assertThat(received).containsExactly("流式", "回答");
        assertThat(answer.answer()).isEqualTo("流式回答");
        verify(chatHistoryService).appendMessage(
                eq("s-1"), eq("u-1"), eq(ChatHistoryService.ROLE_ASSISTANT), eq("流式回答"),
                eq("[{\"source\":\"退款说明.pdf\",\"score\":0.72,\"text\":\"文档片段\"}]"));
    }

    @Test
    void chatStream_keepsPartialAnswerWhenUpstreamFails() throws Exception {
        ChatSession session = new ChatSession("s-1", "u-1", "标题", 0, null, null);
        when(chatHistoryService.requireSession("s-1")).thenReturn(session);
        when(embeddingClient.embed(anyString(), anyString(), anyInt())).thenReturn(List.of(0.1f));
        when(milvusUtil.search(anyString(), any()))
                .thenReturn(List.of(new RagRef("服务条款.pdf", 0.66, "片段")));
        doAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(1);
            onDelta.accept("已生成一半");
            throw new IllegalStateException("上游连接中断");
        }).when(chatClient).stream(anyString(), any());

        assertThatThrownBy(() -> ragService.chatStream("问题", "s-1", "u-1", delta -> {
        }))
                .hasMessageContaining("上游连接中断");

        verify(chatHistoryService).appendMessage(
                eq("s-1"), eq("u-1"), eq(ChatHistoryService.ROLE_ASSISTANT),
                eq("已生成一半\n\n（回答中断）"), isNull());
    }

    @Test
    void chat_rejectsSessionOfAnotherUser() throws Exception {
        when(chatHistoryService.requireSession("s-1"))
                .thenReturn(new ChatSession("s-1", "owner", "标题", 0, null, null));

        assertThatThrownBy(() -> ragService.chat("问题", "s-1", "intruder"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("无权访问");
        verify(embeddingClient, never()).embed(anyString(), anyString(), anyInt());
    }

    @Test
    void chat_rejectsBlankQuestion() {
        assertThatThrownBy(() -> ragService.chat("   ", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("问题不能为空");
    }
}

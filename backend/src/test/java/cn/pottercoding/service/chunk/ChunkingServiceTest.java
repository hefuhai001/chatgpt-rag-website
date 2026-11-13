package cn.pottercoding.service.chunk;

import cn.pottercoding.client.EmbeddingClient;
import cn.pottercoding.utils.TextSplitterUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 分块策略路由与降级：知识库配置 → 全局配置 → fixed 兜底。
 */
@ExtendWith(MockitoExtension.class)
class ChunkingServiceTest {

    private static final ChunkOptions OPTIONS =
            new ChunkOptions(400, 0.12, "text-embedding-v4", 1024);

    /** 足够长的中文文本，保证语义策略能拿到 6 个句子 */
    private static final String TEXT =
            "第一句讲述了保修期的基本规则。第二句说明了保修范围。第三句补充了例外情况。"
                    + "第四句开始介绍退款流程。第五句说明了退款到账时间。第六句提示需要保留凭证。";

    @Mock
    private EmbeddingClient embeddingClient;

    private ChunkingService service(String globalStrategy) {
        SemanticChunkStrategy semantic = new SemanticChunkStrategy(embeddingClient);
        ReflectionTestUtils.setField(semantic, "windowSize", 0);
        ReflectionTestUtils.setField(semantic, "breakpointPercentile", 0.1);
        ReflectionTestUtils.setField(semantic, "minChunkTokens", 0);
        ReflectionTestUtils.setField(semantic, "maxSentences", 2000);

        return new ChunkingService(
                List.of(new FixedSizeChunkStrategy(), new ParagraphChunkStrategy(), semantic),
                globalStrategy);
    }

    @Test
    void blankKbStrategyFollowsGlobalConfig() {
        ChunkingService chunking = service("paragraph");

        assertThat(chunking.globalStrategy()).isEqualTo("paragraph");
        assertThat(chunking.resolve("")).isEqualTo("paragraph");
        assertThat(chunking.resolve(null)).isEqualTo("paragraph");
    }

    @Test
    void kbStrategyOverridesGlobalConfig() {
        ChunkingService chunking = service("fixed");

        assertThat(chunking.resolve("semantic")).isEqualTo("semantic");
        assertThat(chunking.resolve(" SEMANTIC ")).isEqualTo("semantic");
    }

    @Test
    void unknownStrategyFallsBackToFixed() {
        ChunkingService chunking = service("llm-whatever");

        assertThat(chunking.globalStrategy()).isEqualTo("fixed");
        assertThat(chunking.resolve("custom")).isEqualTo("fixed");
        assertThat(chunking.split(TEXT, "custom", OPTIONS))
                .isEqualTo(TextSplitterUtil.splitText(TEXT, OPTIONS.chunkTokens(), OPTIONS.overlapRatio()));
    }

    @Test
    void strategyExceptionFallsBackToFixed() {
        when(embeddingClient.embedAll(anyList(), anyString(), anyInt()))
                .thenThrow(new IllegalStateException("embedding down"));
        ChunkingService chunking = service("semantic");

        List<String> chunks = chunking.split(TEXT, "", OPTIONS);

        assertThat(chunks)
                .isNotEmpty()
                .isEqualTo(TextSplitterUtil.splitText(TEXT, OPTIONS.chunkTokens(), OPTIONS.overlapRatio()));
    }

    @Test
    void blankTextProducesNoChunks() {
        ChunkingService chunking = service("fixed");

        assertThat(chunking.split("   ", "", OPTIONS)).isEmpty();
        assertThat(chunking.split(null, "", OPTIONS)).isEmpty();
    }

    @Test
    void availableStrategiesExposeAllThreeKinds() {
        ChunkingService chunking = service("fixed");

        assertThat(chunking.strategies())
                .extracting(ChunkStrategy::name)
                .containsExactly("fixed", "paragraph", "semantic");
    }

    @Test
    void invalidKbStrategyIsRejectedAtWriteTime() {
        assertThatThrownBy(() -> ChunkStrategyName.normalize("llm"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("不支持的分块策略");
        assertThat(ChunkStrategyName.normalize("")).isEmpty();
        assertThat(ChunkStrategyName.normalize(" Paragraph ")).isEqualTo("paragraph");
    }
}

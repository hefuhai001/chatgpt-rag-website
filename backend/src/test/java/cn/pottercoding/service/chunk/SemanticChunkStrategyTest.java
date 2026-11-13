package cn.pottercoding.service.chunk;

import cn.pottercoding.client.EmbeddingClient;
import cn.pottercoding.utils.TextSplitterUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 语义分块：在相似度骤降处切分，句数不足时回退固定分块。
 */
@ExtendWith(MockitoExtension.class)
class SemanticChunkStrategyTest {

    private static final String TEXT =
            "第一句讲保修规则。第二句讲保修范围。第三句讲保修例外。"
                    + "第四句讲退款流程。第五句讲到账时间。第六句讲保留凭证。";

    private static final ChunkOptions OPTIONS =
            new ChunkOptions(400, 0.12, "text-embedding-v4", 1024);

    @Mock
    private EmbeddingClient embeddingClient;

    private SemanticChunkStrategy strategy;

    @BeforeEach
    void setUp() {
        strategy = new SemanticChunkStrategy(embeddingClient);
        ReflectionTestUtils.setField(strategy, "windowSize", 0);
        ReflectionTestUtils.setField(strategy, "breakpointPercentile", 0.1);
        ReflectionTestUtils.setField(strategy, "minChunkTokens", 0);
        ReflectionTestUtils.setField(strategy, "maxSentences", 2000);
    }

    @Test
    void cutsWhereSemanticSimilarityDrops() {
        // 前三句同属"保修"，后三句同属"退款"，第 3/4 句之间相似度骤降
        when(embeddingClient.embedAll(anyList(), anyString(), anyInt())).thenReturn(List.of(
                List.of(1f, 0f),
                List.of(0.99f, 0.1f),
                List.of(1f, 0.05f),
                List.of(0f, 1f),
                List.of(0.1f, 1f),
                List.of(0f, 0.99f)));

        List<String> chunks = strategy.split(TEXT, OPTIONS);

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0)).contains("第三句");
        assertThat(chunks.get(1)).contains("第四句").doesNotContain("第三句");
    }

    @Test
    void shortTextFallsBackToFixedWithoutCallingEmbedding() {
        String shortText = "只有一句话。";
        int budget = OPTIONS.chunkTokens();

        List<String> chunks = strategy.split(shortText, OPTIONS);

        assertThat(chunks).isEqualTo(TextSplitterUtil.splitText(shortText, budget, OPTIONS.overlapRatio()));
        verify(embeddingClient, never()).embedAll(anyList(), anyString(), anyInt());
    }

    @Test
    void vectorCountMismatchIsTreatedAsFailure() {
        when(embeddingClient.embedAll(anyList(), anyString(), anyInt()))
                .thenReturn(List.of(List.of(1f, 0f)));

        try {
            strategy.split(TEXT, OPTIONS);
        } catch (IllegalStateException e) {
            assertThat(e).hasMessageContaining("向量条数与句子数不一致");
            return;
        }
        throw new AssertionError("向量条数不一致时应抛异常，交给上层回退");
    }
}

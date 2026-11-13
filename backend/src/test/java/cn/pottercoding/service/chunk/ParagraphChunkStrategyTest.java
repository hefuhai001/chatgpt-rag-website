package cn.pottercoding.service.chunk;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 段落分块：标题注入 + 不跨主题并段 + 完整段落不被切开。
 */
class ParagraphChunkStrategyTest {

    private final ParagraphChunkStrategy strategy = new ParagraphChunkStrategy();

    private static ChunkOptions options(double overlapRatio) {
        return new ChunkOptions(400, overlapRatio, "text-embedding-v4", 1024);
    }

    @Test
    void differentHeadingsNeverMergedAndHeadingIsPrefixed() {
        String text = "一、保修政策\n\n保修期为一年。\n\n二、退款政策\n\n支持七天无理由退款。";

        List<String> chunks = strategy.split(text, options(0));

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0)).startsWith("一、保修政策").contains("保修期为一年");
        assertThat(chunks.get(1)).startsWith("二、退款政策").contains("支持七天无理由退款");
    }

    @Test
    void shortParagraphsUnderSameHeadingAreMerged() {
        String text = "一、总则\n\n第一段说明适用范围。\n\n第二段说明生效时间。";

        List<String> chunks = strategy.split(text, options(0));

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0)).contains("第一段说明适用范围").contains("第二段说明生效时间");
    }

    @Test
    void longParagraphIsSplitIntoBudgetSizedChunks() {
        StringBuilder paragraph = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            paragraph.append("这是第").append(i).append("句用于验证超长段落会被拆分。");
        }
        String text = "一、长段落\n\n" + paragraph;

        List<String> chunks = strategy.split(text, options(0));

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk).isNotBlank());
    }

    @Test
    void emptyTextProducesNoChunks() {
        assertThat(strategy.split("  \n\n ", options(0.12))).isEmpty();
    }
}

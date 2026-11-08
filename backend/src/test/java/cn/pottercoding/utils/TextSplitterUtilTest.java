package cn.pottercoding.utils;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextSplitterUtilTest {

    private static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    /** 生成 "第1句。第2句。…"，便于校验重叠与顺序 */
    private static String numberedSentences(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            sb.append('第').append(i).append("句。");
        }
        return sb.toString();
    }

    private static String lastLine(String text) {
        int index = text.lastIndexOf('\n');
        return index < 0 ? text : text.substring(index + 1);
    }

    @Test
    void splitText_returnsEmptyForNullAndBlank() {
        assertThat(TextSplitterUtil.splitText(null)).isEmpty();
        assertThat(TextSplitterUtil.splitText("")).isEmpty();
        assertThat(TextSplitterUtil.splitText("  \n\n \t ")).isEmpty();
    }

    @Test
    void splitText_keepsShortTextAsOneChunk() {
        List<String> chunks = TextSplitterUtil.splitText("这是一段很短的说明文字。");

        assertThat(chunks).containsExactly("这是一段很短的说明文字。");
    }

    @Test
    void splitText_mergesSmallParagraphsIntoOneChunk() {
        List<String> chunks = TextSplitterUtil.splitText("第一段内容。\n\n第二段内容。", 400, 0.12);

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0)).contains("第一段内容").contains("第二段内容");
    }

    @Test
    void splitText_keepsHeadingWithFollowingParagraph() {
        String text = "# 保修政策\n\n" + "产品自购买之日起享受一年保修服务。".repeat(12);

        List<String> chunks = TextSplitterUtil.splitText(text, 60, 0.12);

        assertThat(chunks).hasSizeGreaterThan(1);
        // 标题必须和正文在同一块，不能单独成块
        assertThat(chunks.get(0)).startsWith("# 保修政策");
        assertThat(chunks.get(0)).contains("保修服务");
    }

    @Test
    void splitText_splitsOnSentenceBoundary() {
        String text = "这是一句用于测试分块的完整句子。".repeat(40);

        List<String> chunks = TextSplitterUtil.splitText(text, 100, 0.12);

        assertThat(chunks).hasSizeGreaterThan(1);
        for (String chunk : chunks) {
            // 每块都以句末标点结尾，说明没有把句子从中间截断
            assertThat(chunk).endsWith("。");
        }
    }

    @Test
    void splitText_addsOverlapBetweenChunks() {
        String text = numberedSentences(100);

        List<String> chunks = TextSplitterUtil.splitText(text, 100, 0.15);

        assertThat(chunks).hasSizeGreaterThan(1);
        // 第二块开头重复第一块末尾的句子，说明重叠生效
        String previousLastSentence = lastLine(chunks.get(0));
        assertThat(chunks.get(1)).contains(previousLastSentence);
        assertThat(chunks.get(1)).doesNotStartWith("第1句。");
    }

    @Test
    void splitText_keepsOverlapWithinBudget() {
        List<String> chunks = TextSplitterUtil.splitText(numberedSentences(100), 100, 0.12);

        int budget = 100;
        int overlapAllowance = (int) Math.floor(budget * 0.12);
        for (String chunk : chunks) {
            // 重叠只加在块首，因此总预算 = 预算 + 一句的余量
            assertThat(TextSplitterUtil.estimateTokens(chunk)).isLessThanOrEqualTo(budget + overlapAllowance + 10);
        }
    }

    @Test
    void splitText_disablesOverlapWhenRatioIsZero() {
        List<String> chunks = TextSplitterUtil.splitText(numberedSentences(100), 100, 0);

        assertThat(chunks).hasSizeGreaterThan(1);
        // 无重叠时第二块从新句子开始，不会重复上一块末尾
        assertThat(chunks.get(1)).doesNotStartWith(lastLine(chunks.get(0)) + "\n");
    }

    @Test
    void splitText_hardSplitsTextWithoutPunctuation() {
        String text = "a".repeat(3000);

        List<String> chunks = TextSplitterUtil.splitText(text, 200, 0);

        assertThat(chunks).hasSize(4);
        for (String chunk : chunks) {
            assertThat(TextSplitterUtil.estimateTokens(chunk)).isLessThanOrEqualTo(200);
            assertThat(chunk.length()).isLessThanOrEqualTo(800);
        }
        assertThat(String.join("", chunks)).isEqualTo(text);
    }

    @Test
    void splitText_respectsMilvusByteLimitForChinese() {
        String text = "中".repeat(3000);

        List<String> chunks = TextSplitterUtil.splitText(text, 800, 0.12);

        assertThat(chunks).isNotEmpty();
        for (String chunk : chunks) {
            // Milvus text 字段是 VarChar(2000)，这里必须留出余量
            assertThat(bytes(chunk)).isLessThanOrEqualTo(TextSplitterUtil.MAX_CHUNK_BYTES);
        }
        assertThat(String.join("", chunks).replace("\n", "")).contains("中".repeat(3000));
    }

    @Test
    void splitText_keepsTableRowsIntact() {
        String header = "条款 | 保修期 | 备注";
        String rows = "第1条 | 12个月 | 以发票为准\n".repeat(30);

        List<String> chunks = TextSplitterUtil.splitText(header + "\n" + rows, 40, 0.12);

        assertThat(chunks).hasSizeGreaterThan(1);
        for (String chunk : chunks) {
            for (String line : chunk.split("\n")) {
                // 每一行要么是表头，要么三个单元格都完整
                assertThat(line).satisfiesAnyOf(
                        row -> assertThat(row).isEqualTo(header),
                        row -> assertThat(row).contains("第1条").contains("|").contains("以发票为准"));
            }
        }
    }

    @Test
    void splitText_coversEveryParagraphStart() {
        String text = "段落一开头介绍业务范围。\n\n段落二开头介绍收费标准。\n\n段落三开头介绍售后流程。";

        List<String> chunks = TextSplitterUtil.splitText(text, 20, 0.12);

        assertThat(chunks).hasSizeGreaterThan(1);
        String joined = String.join("\n", chunks);
        assertThat(joined)
                .contains("段落一开头")
                .contains("段落二开头")
                .contains("段落三开头");
    }

    @Test
    void estimateTokens_countsChinesePerCharAndEnglishPerFourChars() {
        assertThat(TextSplitterUtil.estimateTokens("中文四个字")).isEqualTo(5);
        assertThat(TextSplitterUtil.estimateTokens("abcdefgh")).isEqualTo(2);
        assertThat(TextSplitterUtil.estimateTokens("")).isZero();
    }
}

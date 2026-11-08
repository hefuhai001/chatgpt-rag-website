package cn.pottercoding.utils;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextSplitterUtilTest {

    @Test
    void splitText_splitsByFixedSize() {
        List<String> chunks = TextSplitterUtil.splitText("abcdefghij", 4);

        assertThat(chunks).containsExactly("abcd", "efgh", "ij");
    }

    @Test
    void splitText_defaultChunkSizeIs512() {
        String text = "a".repeat(1025);

        List<String> chunks = TextSplitterUtil.splitText(text);

        assertThat(chunks).hasSize(3);
        assertThat(chunks.get(0)).hasSize(512);
        assertThat(chunks.get(2)).hasSize(1);
    }

    @Test
    void splitText_returnsEmptyListForBlankInput() {
        assertThat(TextSplitterUtil.splitText("")).isEmpty();
    }

    @Test
    void splitText_trimsEachChunk() {
        List<String> chunks = TextSplitterUtil.splitText("  abc  ", 100);

        assertThat(chunks).containsExactly("abc");
    }
}

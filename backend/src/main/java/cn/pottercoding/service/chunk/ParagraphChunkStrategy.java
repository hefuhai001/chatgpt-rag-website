package cn.pottercoding.service.chunk;

import cn.pottercoding.utils.TextSplitterUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 段落分块：以"完整段落"为最小单位，绝不从段落中间切开。
 * <p>
 * 与固定分块的区别：
 * <ol>
 *   <li>只有单个段落本身超过 token 预算时才降级到句子 / 硬切；</li>
 *   <li>相邻段落只在"同一标题下、当前块还不足 {@code min-chunk-tokens}"时才合并，
 *       既避免碎片，也不会把两个主题不同的长段落拼在一起；</li>
 *   <li>可选把所属标题拼到每块开头，弥补"正文只有『3 年』、标题才是『保修期』"这类语义缺失。</li>
 * </ol>
 * 本类无状态（Spring 单例），每次调用新建累加器。
 */
@Component
public class ParagraphChunkStrategy implements ChunkStrategy {

    /**
     * 是否把最近的标题拼到块开头
     */
    @Value("${rag.paragraph.include-heading:true}")
    private boolean includeHeading = true;

    /**
     * 合并相邻段落的 token 下限：当前块小于该值时才继续并段
     */
    @Value("${rag.paragraph.min-chunk-tokens:120}")
    private int minChunkTokens = 120;

    @Override
    public String name() {
        return ChunkStrategyName.PARAGRAPH.code();
    }

    @Override
    public String label() {
        return ChunkStrategyName.PARAGRAPH.label();
    }

    @Override
    public String description() {
        return ChunkStrategyName.PARAGRAPH.description();
    }

    @Override
    public List<String> split(String text, ChunkOptions options) {
        String normalized = TextSplitterUtil.normalize(text);
        if (normalized.isBlank()) {
            return List.of();
        }
        int budget = Math.max(1, options.chunkTokens());
        int minTokens = Math.max(0, Math.min(minChunkTokens, budget));

        List<String> chunks = new ArrayList<>();
        Accumulator current = new Accumulator();
        String heading = "";

        for (String block : normalized.split("\\n{2,}")) {
            String paragraph = block.strip();
            if (paragraph.isEmpty()) {
                continue;
            }
            // 标题只作为后续段落的上下文，不单独成块（避免检索到无正文的标题）
            if (TextSplitterUtil.isHeading(paragraph) && !paragraph.contains("\n")) {
                heading = paragraph;
                continue;
            }
            if (TextSplitterUtil.fits(paragraph, budget)) {
                append(chunks, current, paragraph, heading, budget, minTokens);
                continue;
            }
            // 超长段落：先封当前块，再按句子（必要时硬切）拆成多片
            flush(chunks, current);
            for (String piece : splitOversizeParagraph(paragraph, budget)) {
                append(chunks, current, piece, heading, budget, minTokens);
            }
        }
        flush(chunks, current);
        if (chunks.isEmpty() && !heading.isEmpty()) {
            chunks.add(heading);
        }
        return applyOverlap(chunks, options);
    }

    /**
     * 段落是原子单位：同一标题下、当前块还很小的时候才并段，否则另起一块
     */
    private void append(List<String> chunks, Accumulator current, String paragraph,
                        String heading, int budget, int minTokens) {
        if (current.isEmpty()) {
            current.start(withHeading(paragraph, heading, budget), heading);
            return;
        }
        String merged = current.text + "\n" + paragraph;
        boolean sameSection = heading.equals(current.heading);
        boolean fitsTogether = TextSplitterUtil.fits(merged, budget);
        boolean currentTooSmall = TextSplitterUtil.estimateTokens(current.text.toString()) < minTokens;
        if (sameSection && fitsTogether && currentTooSmall) {
            current.append(paragraph);
            return;
        }
        flush(chunks, current);
        current.start(withHeading(paragraph, heading, budget), heading);
    }

    /**
     * 拆分超长段落：句子优先，单句仍然超预算时才硬切
     */
    private List<String> splitOversizeParagraph(String paragraph, int budget) {
        List<String> pieces = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        for (String line : paragraph.split("\n")) {
            for (String sentence : TextSplitterUtil.splitSentences(line)) {
                if (!TextSplitterUtil.fits(sentence, budget)) {
                    flush(pieces, buffer);
                    pieces.addAll(TextSplitterUtil.hardSplit(sentence, budget));
                    continue;
                }
                if (buffer.isEmpty()) {
                    buffer.append(sentence);
                } else if (TextSplitterUtil.fits(buffer + "\n" + sentence, budget)) {
                    buffer.append('\n').append(sentence);
                } else {
                    pieces.add(buffer.toString());
                    buffer.setLength(0);
                    buffer.append(sentence);
                }
            }
        }
        flush(pieces, buffer);
        return pieces;
    }

    /**
     * 标题 + 正文；拼上后超出预算时放弃标题，保证正文完整
     */
    private String withHeading(String paragraph, String heading, int budget) {
        if (!includeHeading || heading.isEmpty()) {
            return paragraph;
        }
        String withPrefix = heading + "\n" + paragraph;
        return TextSplitterUtil.fits(withPrefix, budget) ? withPrefix : paragraph;
    }

    private List<String> applyOverlap(List<String> chunks, ChunkOptions options) {
        int overlapTokens = options.overlapTokens();
        if (overlapTokens <= 0 || chunks.size() <= 1) {
            return chunks;
        }
        return TextSplitterUtil.addOverlap(chunks, overlapTokens);
    }

    private static void flush(List<String> chunks, StringBuilder buffer) {
        if (!buffer.isEmpty()) {
            chunks.add(buffer.toString());
            buffer.setLength(0);
        }
    }

    private static void flush(List<String> chunks, Accumulator current) {
        if (!current.isEmpty()) {
            chunks.add(current.text.toString());
            current.reset();
        }
    }

    /**
     * 当前块累加器：正文 + 所属标题（用于判断能否并段）
     */
    private static final class Accumulator {

        private StringBuilder text = new StringBuilder();

        private String heading = "";

        void start(String value, String heading) {
            text = new StringBuilder(value);
            this.heading = heading;
        }

        void append(String paragraph) {
            text.append('\n').append(paragraph);
        }

        boolean isEmpty() {
            return text.isEmpty();
        }

        void reset() {
            text = new StringBuilder();
            heading = "";
        }
    }
}

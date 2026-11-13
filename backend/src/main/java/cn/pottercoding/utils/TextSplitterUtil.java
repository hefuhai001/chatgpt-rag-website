package cn.pottercoding.utils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 文本分块：按 token 预算切分，段落 / 标题 / 句子优先，块间保留重叠。
 * <p>
 * 设计取舍：
 * <ol>
 *   <li>用 token 而不是字符计量，才能和模型上下文及 embedding 上限对齐。这里不引入 tokenizer
 *       依赖，采用"中日韩字符 1 token、其余字符 4 字符 1 token"的估算：对中文文档误差很小，
 *       对英文/代码偏保守（宁可切小一点）。</li>
 *   <li>逐级降级：空行分段 → 段内按行（表格/列表）→ 按句子 → 按字符硬切，
 *       尽量不把句子和表格行从中间截断。</li>
 *   <li>相邻块保留约 10%~15% 的重叠，避免跨块的语义只出现在其中一块里。</li>
 *   <li>Milvus 的 VarChar(2000) 按 <b>UTF-8 字节</b>计算，因此每块同时受字节上限约束，
 *       否则较长的中文块写入时会直接报错。</li>
 * </ol>
 */
public final class TextSplitterUtil {

    /** 默认分块预算（token）：中文约 400 字，英文约 1600 字符 */
    public static final int DEFAULT_CHUNK_TOKENS = 400;

    /** 默认重叠比例：12%（建议区间 10%~15%） */
    public static final double DEFAULT_OVERLAP_RATIO = 0.12;

    /**
     * 单块 UTF-8 字节上限。Milvus 集合里 text 字段是 VarChar(2000)，
     * 这里留出余量，避免中英文混排时刚好越界。
     */
    static final int MAX_CHUNK_BYTES = 1800;

    /** 标题判定：标题行最长字符数 */
    private static final int HEADING_MAX_LENGTH = 60;

    private TextSplitterUtil() {
    }

    /**
     * 使用默认参数分块
     */
    public static List<String> splitText(String text) {
        return splitText(text, DEFAULT_CHUNK_TOKENS, DEFAULT_OVERLAP_RATIO);
    }

    /**
     * 分块主入口
     *
     * @param text         原始文本
     * @param chunkTokens  每块 token 预算（&lt;=0 时按 1 处理）
     * @param overlapRatio 相邻块重叠比例，取值 0~0.5（0 表示不重叠）
     * @return 分块结果，按原文顺序排列；空输入返回空列表
     */
    public static List<String> splitText(String text, int chunkTokens, double overlapRatio) {
        if (text == null) {
            return List.of();
        }
        String normalized = normalize(text);
        if (normalized.isEmpty()) {
            return List.of();
        }

        int budget = Math.max(1, chunkTokens);
        List<String> chunks = assemble(segment(normalized, budget), budget);
        if (chunks.size() <= 1) {
            return chunks;
        }

        double ratio = Math.min(Math.max(overlapRatio, 0d), 0.5d);
        int overlapTokens = (int) Math.floor(budget * ratio);
        return overlapTokens > 0 ? addOverlap(chunks, overlapTokens) : chunks;
    }

    /**
     * 估算文本的 token 数（中文 1 字 1 token，其余 4 字符 1 token）。
     * <p>
     * public 供其他分块策略复用（见 {@code cn.pottercoding.service.chunk}）。
     */
    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        double tokens = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            tokens += estimateToken(codePoint);
            i += Character.charCount(codePoint);
        }
        return (int) Math.ceil(tokens);
    }

    /**
     * 统一换行符、去掉行尾空白、把连续空行压成一个段落分隔。
     * 不做全文 trim，避免破坏表格行的对齐语义。
     * <p>
     * public 供其他分块策略复用。
     */
    public static String normalize(String text) {
        String unified = text.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder sb = new StringBuilder(unified.length());
        int blankLines = 0;
        for (String line : unified.split("\n", -1)) {
            String content = line.strip();
            if (content.isEmpty()) {
                blankLines++;
                continue;
            }
            if (sb.length() > 0) {
                sb.append(blankLines > 0 ? "\n\n" : "\n");
            }
            sb.append(content);
            blankLines = 0;
        }
        return sb.toString();
    }

    /**
     * 把原文拆成"原子单元"：段落、标题、表格行、句子，直到每个单元都放得进预算。
     */
    private static List<Unit> segment(String text, int budget) {
        List<Unit> units = new ArrayList<>();
        for (String paragraph : text.split("\n{2,}")) {
            String content = paragraph.strip();
            if (content.isEmpty()) {
                continue;
            }
            // 整段放得下就保留段落语义，不再往下拆
            if (fits(content, budget)) {
                units.add(new Unit(content, isHeading(content)));
                continue;
            }
            for (String line : content.split("\n")) {
                String row = line.strip();
                if (row.isEmpty()) {
                    continue;
                }
                if (fits(row, budget)) {
                    units.add(new Unit(row, isHeading(row)));
                    continue;
                }
                for (String sentence : splitSentences(row)) {
                    if (fits(sentence, budget)) {
                        units.add(new Unit(sentence, false));
                    } else {
                        for (String piece : hardSplit(sentence, budget)) {
                            units.add(new Unit(piece, false));
                        }
                    }
                }
            }
        }
        return units;
    }

    /**
     * 贪心拼接：按顺序把单元塞进当前块，放不下就封块。
     * 若当前块里只有标题，则允许它跟着下一段正文一起走，避免标题孤立成一块。
     */
    private static List<String> assemble(List<Unit> units, int budget) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean headingOnly = false;

        for (Unit unit : units) {
            if (current.isEmpty()) {
                current.append(unit.text());
                headingOnly = unit.heading();
                continue;
            }
            String candidate = current + "\n" + unit.text();
            boolean overBudget = !fits(candidate, budget);
            boolean overBytes = utf8Length(candidate) > MAX_CHUNK_BYTES;
            if (overBytes || (overBudget && !headingOnly)) {
                chunks.add(current.toString());
                current = new StringBuilder(unit.text());
                headingOnly = unit.heading();
            } else {
                current = new StringBuilder(candidate);
                headingOnly = false;
            }
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    /**
     * 为每个块（除首块）前置上一块末尾约 overlapTokens 的内容。
     * 重叠部分尽量从句子/行边界开始，且合并后不得突破字节上限。
     * <p>
     * public 供其他分块策略复用。
     */
    public static List<String> addOverlap(List<String> chunks, int overlapTokens) {
        List<String> result = new ArrayList<>(chunks.size());
        result.add(chunks.get(0));
        for (int i = 1; i < chunks.size(); i++) {
            String prefix = tail(chunks.get(i - 1), overlapTokens);
            if (prefix.isEmpty()) {
                result.add(chunks.get(i));
                continue;
            }
            String merged = prefix + "\n" + chunks.get(i);
            result.add(utf8Length(merged) > MAX_CHUNK_BYTES ? chunks.get(i) : merged);
        }
        return result;
    }

    /**
     * 取上一块末尾的若干<b>完整</b>句子作为重叠内容，总 token 不超过 maxTokens。
     * 若整块都在重叠范围内（块本身很短），返回空串，避免整块重复。
     */
    private static String tail(String text, int maxTokens) {
        List<String> segments = toSegments(text);
        if (segments.size() <= 1) {
            return "";
        }
        List<String> picked = new ArrayList<>();
        int tokens = 0;
        for (int i = segments.size() - 1; i >= 0; i--) {
            int cost = estimateTokens(segments.get(i));
            if (!picked.isEmpty() && tokens + cost > maxTokens) {
                break;
            }
            picked.add(0, segments.get(i));
            tokens += cost;
            if (tokens >= maxTokens) {
                break;
            }
        }
        if (picked.size() == segments.size()) {
            return "";
        }
        return String.join("\n", picked).strip();
    }

    /**
     * 把块拆成句子序列（行内再按句号切），用于取重叠
     */
    private static List<String> toSegments(String text) {
        List<String> segments = new ArrayList<>();
        for (String line : text.split("\n")) {
            String content = line.strip();
            if (content.isEmpty()) {
                continue;
            }
            segments.addAll(splitSentences(content));
        }
        return segments;
    }

    /**
     * 按句末标点切句，保留标点；英文句点要求后面是空白或结尾，避免切开 1.5 / example.com
     * <p>
     * public 供其他分块策略复用（语义分块的切分粒度就是句子）。
     */
    public static List<String> splitSentences(String text) {
        List<String> sentences = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean end = c == '。' || c == '！' || c == '？' || c == '；'
                    || c == '!' || c == '?' || c == ';';
            if (!end && c == '.') {
                end = i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1));
            }
            if (!end) {
                continue;
            }
            int endIndex = i + 1;
            // 连续标点、右引号、右括号一起归入当前句
            while (endIndex < text.length() && isSentenceTail(text.charAt(endIndex))) {
                endIndex++;
            }
            String sentence = text.substring(start, endIndex).strip();
            if (!sentence.isEmpty()) {
                sentences.add(sentence);
            }
            start = endIndex;
            i = endIndex - 1;
        }
        if (start < text.length()) {
            String rest = text.substring(start).strip();
            if (!rest.isEmpty()) {
                sentences.add(rest);
            }
        }
        return sentences;
    }

    private static boolean isSentenceTail(char c) {
        return c == '”' || c == '’' || c == '）' || c == '】'
                || c == '"' || c == '\'' || c == ')' || c == ']';
    }

    /**
     * 没有句读的超长文本：按字符累计，硬切到预算内（同时受字节上限约束）
     * <p>
     * public 供其他分块策略复用。
     */
    public static List<String> hardSplit(String text, int budget) {
        List<String> pieces = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = start;
            int bytes = 0;
            double tokens = 0;
            while (end < text.length()) {
                int codePoint = text.codePointAt(end);
                int charCount = Character.charCount(codePoint);
                double cost = estimateToken(codePoint);
                int byteCount = utf8Length(codePoint);
                if (tokens + cost > budget || bytes + byteCount > MAX_CHUNK_BYTES) {
                    break;
                }
                tokens += cost;
                bytes += byteCount;
                end += charCount;
            }
            if (end == start) {
                // 单个字符就超预算（配置过小），至少前进一个字符，避免死循环
                end = start + Character.charCount(text.codePointAt(start));
            }
            pieces.add(text.substring(start, end));
            start = end;
        }
        return pieces;
    }

    /**
     * 标题判定：单行、足够短、无句末标点，且符合常见的章节编号样式
     * <p>
     * public 供其他分块策略复用。
     */
    public static boolean isHeading(String text) {
        if (text.contains("\n") || text.length() > HEADING_MAX_LENGTH) {
            return false;
        }
        String value = text.strip();
        if (value.isEmpty() || value.matches(".*[。！？.!?]$")) {
            return false;
        }
        if (value.startsWith("#")) {
            return true;
        }
        // 一、 / （一） / 第X章
        if (value.matches("^(?:[一二三四五六七八九十百]+[、.．]|（[一二三四五六七八九十]+）"
                + "|第[一二三四五六七八九十百\\d]+[章节篇部分]).*")) {
            return true;
        }
        // 1. / 1.1 / 1)
        return value.matches("^\\d+(?:\\.\\d+)*(?:[.、．)）]|\\s)\\s*\\S.*");
    }

    /**
     * 是否同时满足 token 预算与字节上限
     * <p>
     * public 供其他分块策略复用。
     */
    public static boolean fits(String text, int budget) {
        return estimateTokens(text) <= budget && utf8Length(text) <= MAX_CHUNK_BYTES;
    }

    private static double estimateToken(int codePoint) {
        return isCjk(codePoint) ? 1.0 : 0.25;
    }

    private static boolean isCjk(int codePoint) {
        return (codePoint >= 0x4E00 && codePoint <= 0x9FFF)     // CJK 统一汉字
                || (codePoint >= 0x3400 && codePoint <= 0x4DBF) // 扩展 A
                || (codePoint >= 0x3000 && codePoint <= 0x303F) // 中文标点
                || (codePoint >= 0xFF00 && codePoint <= 0xFFEF) // 全角字符
                || (codePoint >= 0x3040 && codePoint <= 0x30FF) // 日文假名
                || (codePoint >= 0xAC00 && codePoint <= 0xD7AF); // 韩文
    }

    private static int utf8Length(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static int utf8Length(int codePoint) {
        if (codePoint <= 0x7F) {
            return 1;
        }
        if (codePoint <= 0x7FF) {
            return 2;
        }
        return codePoint <= 0xFFFF ? 3 : 4;
    }

    /**
     * 分块原子单元；heading 用于保证标题不被孤立
     */
    private record Unit(String text, boolean heading) {
    }
}

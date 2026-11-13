package cn.pottercoding.service.chunk;

import cn.pottercoding.client.EmbeddingClient;
import cn.pottercoding.utils.TextSplitterUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 语义分块：用向量模型比较相邻句子的语义相似度，在相似度骤降处切分。
 * <p>
 * 实现要点：
 * <ol>
 *   <li>先按句子切（粒度太粗找不到断点，太细噪声大）；</li>
 *   <li>相邻句相似度做窗口平滑，避免个别短句（"如下图"）造成乱切；</li>
 *   <li>取相似度最低的 {@code breakpoint-percentile} 分位作为断点阈值；</li>
 *   <li>断点处若当前块还不足 {@code min-chunk-tokens}，不切，避免碎片；</li>
 *   <li>句子数超过 {@code max-sentences} 时放弃语义分块（回退固定分块），
 *       防止一次上传把几百次 embedding 请求打在同步接口上。</li>
 * </ol>
 * <p>
 * 注意：向量化按知识库自己的模型 / 维度执行，不同模型的向量空间不可比。
 */
@Component
@RequiredArgsConstructor
public class SemanticChunkStrategy implements ChunkStrategy {

    /**
     * 相邻窗口平滑半径（0 表示不平滑）
     */
    @Value("${rag.semantic.window-size:1}")
    private int windowSize = 1;

    /**
     * 断点比例：取相似度最低的这一比例位置作为阈值，建议 0.05~0.2
     */
    @Value("${rag.semantic.breakpoint-percentile:0.1}")
    private double breakpointPercentile = 0.1;

    /**
     * 块的最小 token 数，低于该值不切分
     */
    @Value("${rag.semantic.min-chunk-tokens:120}")
    private int minChunkTokens = 120;

    /**
     * 语义分块允许的最大句子数，超过则回退固定分块
     */
    @Value("${rag.semantic.max-sentences:2000}")
    private int maxSentences = 2000;

    /**
     * 句子数过少时没有统计意义，直接回退固定分块
     */
    private static final int MIN_SENTENCES = 4;

    private final EmbeddingClient embeddingClient;

    @Override
    public String name() {
        return ChunkStrategyName.SEMANTIC.code();
    }

    @Override
    public String label() {
        return ChunkStrategyName.SEMANTIC.label();
    }

    @Override
    public String description() {
        return ChunkStrategyName.SEMANTIC.description();
    }

    @Override
    public List<String> split(String text, ChunkOptions options) {
        String normalized = TextSplitterUtil.normalize(text);
        if (normalized.isBlank()) {
            return List.of();
        }
        int budget = Math.max(1, options.chunkTokens());

        List<String> sentences = toSentences(normalized, budget);
        if (sentences.size() < MIN_SENTENCES || sentences.size() > maxSentences) {
            return TextSplitterUtil.splitText(text, options.chunkTokens(), options.overlapRatio());
        }

        List<List<Float>> vectors = embeddingClient.embedAll(
                sentences, options.embeddingModel(), options.vectorDim());
        if (vectors == null || vectors.size() != sentences.size()) {
            throw new IllegalStateException("语义分块失败：向量条数与句子数不一致");
        }

        List<String> chunks = assemble(sentences, vectors, budget);
        int overlapTokens = options.overlapTokens();
        if (overlapTokens <= 0 || chunks.size() <= 1) {
            return chunks;
        }
        return TextSplitterUtil.addOverlap(chunks, overlapTokens);
    }

    /**
     * 拆句：按段落 / 行遍历，保证句子不跨行拼接；超预算的单句硬切
     */
    private List<String> toSentences(String normalized, int budget) {
        List<String> sentences = new ArrayList<>();
        for (String paragraph : normalized.split("\\n{2,}")) {
            for (String line : paragraph.split("\n")) {
                for (String sentence : TextSplitterUtil.splitSentences(line)) {
                    if (TextSplitterUtil.fits(sentence, budget)) {
                        sentences.add(sentence);
                    } else {
                        sentences.addAll(TextSplitterUtil.hardSplit(sentence, budget));
                    }
                }
            }
        }
        return sentences;
    }

    /**
     * 按断点拼接块：相似度低于阈值的相邻句子之间开口子
     */
    private List<String> assemble(List<String> sentences, List<List<Float>> vectors, int budget) {
        double[] similarities = smooth(similarities(vectors));
        double threshold = percentile(similarities, breakpointPercentile);
        int minTokens = Math.max(0, Math.min(minChunkTokens, budget));

        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < sentences.size(); i++) {
            String sentence = sentences.get(i);
            if (current.isEmpty()) {
                current.append(sentence);
                continue;
            }
            boolean boundary = i > 0 && similarities[i - 1] <= threshold;
            boolean bigEnough = TextSplitterUtil.estimateTokens(current.toString()) >= minTokens;
            boolean overBudget = !TextSplitterUtil.fits(current + "\n" + sentence, budget);
            if (overBudget || (boundary && bigEnough)) {
                chunks.add(current.toString());
                current.setLength(0);
                current.append(sentence);
            } else {
                current.append('\n').append(sentence);
            }
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    /**
     * 相邻句子余弦相似度
     */
    private static double[] similarities(List<List<Float>> vectors) {
        double[] sims = new double[vectors.size() - 1];
        for (int i = 0; i < sims.length; i++) {
            sims[i] = cosine(vectors.get(i), vectors.get(i + 1));
        }
        return sims;
    }

    /**
     * 移动平均平滑：窗口内取均值，w=0 时原样返回
     */
    private double[] smooth(double[] sims) {
        if (windowSize <= 0 || sims.length < 3) {
            return sims;
        }
        double[] result = new double[sims.length];
        for (int i = 0; i < sims.length; i++) {
            int from = Math.max(0, i - windowSize);
            int to = Math.min(sims.length - 1, i + windowSize);
            double sum = 0;
            for (int j = from; j <= to; j++) {
                sum += sims[j];
            }
            result[i] = sum / (to - from + 1);
        }
        return result;
    }

    /**
     * 取 p 分位值（0~1），用于确定断点阈值
     */
    static double percentile(double[] values, double p) {
        if (values.length == 0) {
            return 0;
        }
        double ratio = Math.min(Math.max(p, 0d), 1d);
        double[] sorted = Arrays.copyOf(values, values.length);
        Arrays.sort(sorted);
        int index = (int) Math.floor(ratio * (sorted.length - 1));
        return sorted[Math.min(index, sorted.length - 1)];
    }

    private static double cosine(List<Float> a, List<Float> b) {
        int size = Math.min(a.size(), b.size());
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < size; i++) {
            double x = a.get(i);
            double y = b.get(i);
            dot += x * y;
            normA += x * x;
            normB += y * y;
        }
        if (normA == 0 || normB == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}

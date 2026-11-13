package cn.pottercoding.service.chunk;

/**
 * 一次分块所需的上下文参数。
 * <p>
 * 语义分块要按知识库自己的向量模型 / 维度算相似度（不同模型的向量空间不可比），
 * 因此把 embedding 信息一并传进来，而不是让策略去读全局配置。
 *
 * @param chunkTokens   每块 token 预算
 * @param overlapRatio  相邻块重叠比例（0~0.5）
 * @param embeddingModel 该知识库的向量模型名
 * @param vectorDim     该知识库的向量维度
 */
public record ChunkOptions(
        int chunkTokens,
        double overlapRatio,
        String embeddingModel,
        int vectorDim
) {

    /**
     * 重叠部分的 token 数
     */
    public int overlapTokens() {
        double ratio = Math.min(Math.max(overlapRatio, 0d), 0.5d);
        return (int) Math.floor(Math.max(1, chunkTokens) * ratio);
    }
}

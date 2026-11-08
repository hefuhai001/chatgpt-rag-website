package cn.pottercoding.model;

/**
 * 检索命中的知识库片段。
 *
 * @param source 来源文件名
 * @param score  相似度（COSINE，越大越相似）
 * @param text   片段正文
 */
public record RagRef(
        String source,
        double score,
        String text
) {
}

package cn.pottercoding.model;

/**
 * 知识库（对应 Milvus 里的一个集合）
 */
public record KnowledgeBase(
        String id,
        String name,
        String collectionName,
        String embeddingModel,
        int vectorDim,
        String description,
        int docCount,
        String createdAt
) {
}

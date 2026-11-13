package cn.pottercoding.model;

/**
 * 知识库（对应 Milvus 里的一个集合）
 *
 * @param chunkStrategy 分块策略：fixed / paragraph / semantic；空串表示跟随全局配置
 */
public record KnowledgeBase(
        String id,
        String name,
        String collectionName,
        String embeddingModel,
        int vectorDim,
        String description,
        int docCount,
        String chunkStrategy,
        String createdAt
) {
}

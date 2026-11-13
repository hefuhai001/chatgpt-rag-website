package cn.pottercoding.model;

/**
 * 已入库文档的元数据
 */
public record DocumentMeta(
        String id,
        String kbId,
        String fileName,
        int chunkCount,
        long sizeBytes,
        String uploadedAt
) {
}

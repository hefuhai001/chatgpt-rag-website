package cn.pottercoding.entity;

import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.utils.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 已入库文档登记表实体（表 {@code rag_document}）
 */
@Entity
@Table(name = "rag_document")
@Getter
@Setter
@NoArgsConstructor
public class DocumentEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    /**
     * 所属知识库 ID，同名文件的唯一性按知识库隔离
     */
    @Column(name = "kb_id", length = 64, nullable = false)
    private String kbId = "kb-default";

    @Column(name = "file_name", length = 255, nullable = false)
    private String fileName;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;

    public DocumentMeta toModel() {
        return new DocumentMeta(id, kbId, fileName, chunkCount, sizeBytes, TimeUtil.toIsoString(uploadedAt));
    }

    public static DocumentEntity from(DocumentMeta meta) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(meta.id());
        entity.setKbId(meta.kbId());
        entity.setFileName(meta.fileName());
        entity.setChunkCount(meta.chunkCount());
        entity.setSizeBytes(meta.sizeBytes());
        entity.setUploadedAt(TimeUtil.fromIso(meta.uploadedAt()));
        return entity;
    }
}

package cn.pottercoding.entity;

import cn.pottercoding.model.KnowledgeBase;
import cn.pottercoding.utils.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 知识库实体（表 {@code rag_knowledge_base}）
 * <p>
 * 一个知识库对应 Milvus 里的一个集合：{@code collection_name} 由 ID 派生、创建后不可变，
 * 展示名 {@code name} 可随意修改。
 */
@Entity
@Table(name = "rag_knowledge_base")
@Getter
@Setter
@NoArgsConstructor
public class KnowledgeBaseEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "name", length = 128, nullable = false, unique = true)
    private String name;

    @Column(name = "collection_name", length = 128, nullable = false, unique = true)
    private String collectionName;

    /**
     * 向量模型名：决定该库的向量空间与相似度分数的可比范围
     */
    @Column(name = "embedding_model", length = 64, nullable = false)
    private String embeddingModel;

    @Column(name = "vector_dim", nullable = false)
    private int vectorDim;

    @Column(name = "description", length = 255, nullable = false)
    private String description = "";

    /**
     * 文档数（冗余列，读接口会用登记表实算，避免统计失真）
     */
    @Column(name = "doc_count", nullable = false)
    private int docCount;

    /**
     * 分块策略：fixed / paragraph / semantic，空串表示跟随全局 rag.chunk-strategy。
     * 只影响之后上传的文档，已入库的分块不会重算。
     */
    @Column(name = "chunk_strategy", length = 16, nullable = false)
    private String chunkStrategy = "";

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public KnowledgeBase toModel(int actualDocCount) {
        return new KnowledgeBase(
                id,
                name,
                collectionName,
                embeddingModel,
                vectorDim,
                description,
                actualDocCount,
                chunkStrategy == null ? "" : chunkStrategy,
                TimeUtil.toIsoString(createdAt));
    }
}

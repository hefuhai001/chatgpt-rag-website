package cn.pottercoding.service;

import cn.pottercoding.entity.KnowledgeBaseEntity;
import cn.pottercoding.model.KnowledgeBase;
import cn.pottercoding.repository.KnowledgeBaseRepository;
import cn.pottercoding.service.chunk.ChunkStrategyName;
import cn.pottercoding.utils.MilvusUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 知识库（Milvus 集合）管理：登记表 CRUD + 集合生命周期 + 懒加载就绪。
 * <p>
 * 一个知识库对应 Milvus 里的一个集合，集合名由 ID 派生、创建后不可变；
 * 展示名、说明可以随时修改。
 */
@Service
@RequiredArgsConstructor
public class KbService {

    /**
     * 升级前就存在的默认知识库：沿用原集合，存量数据无需迁移
     */
    public static final String DEFAULT_KB_ID = "kb-default";

    /**
     * 升级前的唯一集合名
     */
    public static final String DEFAULT_COLLECTION = "pdf_rag_collection";

    private static final String DEFAULT_KB_NAME = "默认知识库";

    private final KnowledgeBaseRepository kbRepository;

    private final DocumentRegistry documentRegistry;

    private final MilvusUtil milvusUtil;

    /**
     * 新建知识库时使用的向量维度，见 application.yml 的 milvus.vector-dim
     */
    @Value("${milvus.vector-dim:1024}")
    private int defaultVectorDim;

    /**
     * 新建知识库时使用的向量模型，见 application.yml 的 embedding.model
     */
    @Value("${embedding.model:text-embedding-v4}")
    private String defaultEmbeddingModel;

    /**
     * 知识库列表，文档数按登记表实算（避免冗余列失真）
     */
    @Transactional(readOnly = true)
    public List<KnowledgeBase> list() {
        return kbRepository.findAllByOrderByNameAsc().stream()
                .map(entity -> entity.toModel((int) documentRegistry.count(entity.getId())))
                .toList();
    }

    /**
     * 取知识库元数据；{@code kbId} 为空时回落到默认知识库
     */
    @Transactional(readOnly = true)
    public KnowledgeBase require(String kbId) {
        String id = (kbId == null || kbId.isBlank()) ? defaultKbId() : kbId.trim();
        return kbRepository.findById(id)
                .map(entity -> entity.toModel((int) documentRegistry.count(entity.getId())))
                .orElseThrow(() -> new IllegalArgumentException("知识库不存在：" + id));
    }

    /**
     * 默认知识库 ID：内置库被删除时退回第一个知识库
     */
    @Transactional(readOnly = true)
    public String defaultKbId() {
        if (kbRepository.existsById(DEFAULT_KB_ID)) {
            return DEFAULT_KB_ID;
        }
        return kbRepository.findAllByOrderByNameAsc().stream()
                .findFirst()
                .map(KnowledgeBaseEntity::getId)
                .orElseThrow(() -> new IllegalStateException("系统中没有任何知识库，请先在后台新建"));
    }

    /**
     * 新建知识库（分块策略跟随全局配置）
     */
    @Transactional
    public KnowledgeBase create(String name, String description) {
        return create(name, description, null);
    }

    /**
     * 新建知识库：先在 Milvus 建集合，成功后再落库；落库失败时回滚集合，避免产生孤儿集合
     *
     * @param chunkStrategy 分块策略，null / 空串表示跟随全局
     */
    @Transactional
    public KnowledgeBase create(String name, String description, String chunkStrategy) {
        String kbName = requireName(name);
        if (kbRepository.existsByName(kbName)) {
            throw new IllegalArgumentException("知识库名称已存在：" + kbName);
        }

        String id = UUID.randomUUID().toString();
        String collectionName = MilvusUtil.collectionNameOf(id);
        int vectorDim = defaultVectorDim;
        String embeddingModel = defaultEmbeddingModel;

        milvusUtil.ensureCollection(collectionName, vectorDim);

        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(id);
        entity.setName(kbName);
        entity.setCollectionName(collectionName);
        entity.setEmbeddingModel(embeddingModel);
        entity.setVectorDim(vectorDim);
        entity.setDescription(description == null ? "" : description.trim());
        entity.setDocCount(0);
        entity.setChunkStrategy(ChunkStrategyName.normalize(chunkStrategy));

        try {
            // flush 立即暴露唯一键冲突，才能在同一次调用里回滚刚建好的集合
            kbRepository.saveAndFlush(entity);
        } catch (RuntimeException e) {
            milvusUtil.dropCollection(collectionName);
            throw e;
        }
        return entity.toModel(0);
    }

    /**
     * 修改展示名与说明（集合名不可改）
     */
    @Transactional
    public KnowledgeBase update(String kbId, String name, String description) {
        return update(kbId, name, description, null);
    }

    /**
     * 修改展示名、说明与分块策略（集合名不可改）。
     * 策略变更只影响之后上传的文档，已入库分块不会重算。
     *
     * @param chunkStrategy null 表示不修改，空串表示改回跟随全局
     */
    @Transactional
    public KnowledgeBase update(String kbId, String name, String description, String chunkStrategy) {
        KnowledgeBaseEntity entity = requireEntity(kbId);
        if (name != null && !name.isBlank()) {
            String kbName = requireName(name);
            if (!kbName.equals(entity.getName()) && kbRepository.existsByName(kbName)) {
                throw new IllegalArgumentException("知识库名称已存在：" + kbName);
            }
            entity.setName(kbName);
        }
        if (description != null) {
            entity.setDescription(description.trim());
        }
        if (chunkStrategy != null) {
            entity.setChunkStrategy(ChunkStrategyName.normalize(chunkStrategy));
        }
        kbRepository.save(entity);
        return entity.toModel((int) documentRegistry.count(entity.getId()));
    }

    /**
     * 删除知识库：先删 Milvus 集合，再删文档登记与知识库记录（不可恢复）
     */
    @Transactional
    public void delete(String kbId) {
        KnowledgeBaseEntity entity = requireEntity(kbId);
        if (kbRepository.count() <= 1) {
            throw new IllegalArgumentException("至少保留一个知识库，不能删除最后一个");
        }

        milvusUtil.dropCollection(entity.getCollectionName());
        documentRegistry.clear(entity.getId());
        kbRepository.deleteById(entity.getId());
    }

    /**
     * 确保知识库对应的集合已创建并加载（懒加载，首次使用时才付出 RPC 成本）
     */
    public void ensureReady(KnowledgeBase kb) {
        milvusUtil.ensureCollection(kb.collectionName(), kb.vectorDim());
    }

    /**
     * 应用启动时保证默认知识库存在：老库升级后首次启动即可正常问答
     */
    @Transactional
    public void ensureDefaultKnowledgeBase() {
        if (kbRepository.existsById(DEFAULT_KB_ID)) {
            return;
        }
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(DEFAULT_KB_ID);
        entity.setName(kbRepository.existsByName(DEFAULT_KB_NAME) ? DEFAULT_KB_NAME + "（升级）" : DEFAULT_KB_NAME);
        entity.setCollectionName(DEFAULT_COLLECTION);
        entity.setEmbeddingModel(defaultEmbeddingModel);
        entity.setVectorDim(defaultVectorDim);
        entity.setDescription("升级前已有的数据");
        entity.setDocCount(0);
        entity.setChunkStrategy("");
        kbRepository.save(entity);
    }

    private KnowledgeBaseEntity requireEntity(String kbId) {
        String id = (kbId == null || kbId.isBlank()) ? defaultKbId() : kbId.trim();
        return kbRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("知识库不存在：" + id));
    }

    private static String requireName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("知识库名称不能为空");
        }
        if (value.length() > 64) {
            throw new IllegalArgumentException("知识库名称不能超过 64 个字符");
        }
        return value;
    }
}

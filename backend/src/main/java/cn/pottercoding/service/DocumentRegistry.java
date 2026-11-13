package cn.pottercoding.service;

import cn.pottercoding.entity.DocumentEntity;
import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * 已入库文档的元数据登记表，通过 Spring Data JPA 持久化到 MySQL 表 {@code rag_document}。
 * Milvus 只存向量和文本，无法直接列出"有哪些文档"，因此单独维护这份登记表。
 * 表结构见 {@code src/main/resources/db/schema.sql}，应用启动时自动创建。
 * <p>
 * 多知识库下所有查询都按 {@code kbId} 隔离：同名文件的覆盖语义从"全局唯一"收敛为"库内唯一"。
 */
@Component
@RequiredArgsConstructor
public class DocumentRegistry {

    private final DocumentRepository documentRepository;

    /**
     * 指定知识库下的全部文档（按上传时间倒序）
     */
    @Transactional(readOnly = true)
    public List<DocumentMeta> list(String kbId) {
        return documentRepository.findByKbIdOrderByUploadedAtDesc(kbId).stream()
                .map(DocumentEntity::toModel)
                .toList();
    }

    /**
     * 全部知识库的文档（用户端侧边栏统计用）
     */
    @Transactional(readOnly = true)
    public List<DocumentMeta> listAll() {
        return documentRepository.findAllByOrderByUploadedAtDesc().stream()
                .map(DocumentEntity::toModel)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<DocumentMeta> find(String id) {
        return documentRepository.findById(id).map(DocumentEntity::toModel);
    }

    /**
     * 按文件名查找（用于"同名文件重复上传时覆盖"），范围限定在同一个知识库内
     */
    @Transactional(readOnly = true)
    public Optional<DocumentMeta> findByFileName(String kbId, String fileName) {
        return documentRepository.findFirstByKbIdAndFileNameOrderByUploadedAtDesc(kbId, fileName)
                .map(DocumentEntity::toModel);
    }

    @Transactional(readOnly = true)
    public long count(String kbId) {
        return documentRepository.countByKbId(kbId);
    }

    @Transactional
    public void add(DocumentMeta meta) {
        documentRepository.save(DocumentEntity.from(meta));
    }

    @Transactional
    public boolean remove(String id) {
        if (!documentRepository.existsById(id)) {
            return false;
        }
        documentRepository.deleteById(id);
        return true;
    }

    /**
     * 清空指定知识库的文档登记
     */
    @Transactional
    public void clear(String kbId) {
        documentRepository.deleteByKbId(kbId);
    }
}

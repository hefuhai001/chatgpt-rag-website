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
 */
@Component
@RequiredArgsConstructor
public class DocumentRegistry {

    private final DocumentRepository documentRepository;

    /**
     * 按上传时间倒序返回全部文档
     */
    @Transactional(readOnly = true)
    public List<DocumentMeta> list() {
        return documentRepository.findAllByOrderByUploadedAtDesc().stream()
                .map(DocumentEntity::toModel)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<DocumentMeta> find(String id) {
        return documentRepository.findById(id).map(DocumentEntity::toModel);
    }

    /**
     * 按文件名查找（用于"同名文件重复上传时覆盖"）
     */
    @Transactional(readOnly = true)
    public Optional<DocumentMeta> findByFileName(String fileName) {
        return documentRepository.findFirstByFileNameOrderByUploadedAtDesc(fileName)
                .map(DocumentEntity::toModel);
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

    @Transactional
    public void clear() {
        documentRepository.deleteAllInBatch();
    }
}

package cn.pottercoding.repository;

import cn.pottercoding.entity.DocumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 文档登记表 {@code rag_document}
 */
public interface DocumentRepository extends JpaRepository<DocumentEntity, String> {

    List<DocumentEntity> findAllByOrderByUploadedAtDesc();

    List<DocumentEntity> findByKbIdOrderByUploadedAtDesc(String kbId);

    Optional<DocumentEntity> findFirstByKbIdAndFileNameOrderByUploadedAtDesc(String kbId, String fileName);

    long countByKbId(String kbId);

    void deleteByKbId(String kbId);
}

package cn.pottercoding.repository;

import cn.pottercoding.entity.KnowledgeBaseEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 知识库登记表 {@code rag_knowledge_base}
 */
public interface KnowledgeBaseRepository extends JpaRepository<KnowledgeBaseEntity, String> {

    List<KnowledgeBaseEntity> findAllByOrderByNameAsc();

    boolean existsByName(String name);

    boolean existsByCollectionName(String collectionName);
}

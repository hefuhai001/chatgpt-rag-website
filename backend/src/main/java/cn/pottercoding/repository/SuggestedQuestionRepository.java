package cn.pottercoding.repository;

import cn.pottercoding.entity.SuggestedQuestionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 问答页推荐问题表 {@code rag_suggested_question}
 */
public interface SuggestedQuestionRepository extends JpaRepository<SuggestedQuestionEntity, String> {

    /**
     * 前台展示用：只取启用的，按排序值升序
     */
    List<SuggestedQuestionEntity> findAllByEnabledTrueOrderBySortOrderAscCreatedAtAsc();

    /**
     * 后台维护用：含已隐藏的
     */
    List<SuggestedQuestionEntity> findAllByOrderBySortOrderAscCreatedAtAsc();
}

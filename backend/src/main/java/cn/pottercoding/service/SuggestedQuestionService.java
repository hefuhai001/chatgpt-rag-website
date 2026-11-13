package cn.pottercoding.service;

import cn.pottercoding.entity.SuggestedQuestionEntity;
import cn.pottercoding.model.SuggestedQuestion;
import cn.pottercoding.repository.SuggestedQuestionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 问答页"试试问"推荐问题维护。
 * <p>
 * 初始数据由 {@code db/schema.sql} 幂等写入，之后完全由后台接口增删改，
 * 前端问答页启动时拉取一次，因此调整推荐问题不需要改代码重新发布。
 */
@Service
@RequiredArgsConstructor
public class SuggestedQuestionService {

    private static final int LABEL_MAX_LENGTH = 64;
    private static final int QUESTION_MAX_LENGTH = 512;
    private static final int ICON_MAX_LENGTH = 64;

    /**
     * 未指定排序值时，追加到末尾的步长
     */
    private static final int SORT_STEP = 10;

    private final SuggestedQuestionRepository questionRepository;

    /**
     * 前台展示：只返回启用的记录
     */
    @Transactional(readOnly = true)
    public List<SuggestedQuestion> listEnabled() {
        return questionRepository.findAllByEnabledTrueOrderBySortOrderAscCreatedAtAsc().stream()
                .map(SuggestedQuestionEntity::toModel)
                .toList();
    }

    /**
     * 后台列表：含已隐藏的记录
     */
    @Transactional(readOnly = true)
    public List<SuggestedQuestion> listAll() {
        return questionRepository.findAllByOrderBySortOrderAscCreatedAtAsc().stream()
                .map(SuggestedQuestionEntity::toModel)
                .toList();
    }

    @Transactional
    public SuggestedQuestion create(String label, String question, String icon, Integer sortOrder) {
        SuggestedQuestionEntity entity = new SuggestedQuestionEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setLabel(requireText(label, "展示文本不能为空", LABEL_MAX_LENGTH));
        entity.setQuestion(requireText(question, "问题内容不能为空", QUESTION_MAX_LENGTH));
        entity.setIcon(normalizeIcon(icon));
        entity.setSortOrder(sortOrder == null ? nextSortOrder() : sortOrder);
        entity.setEnabled(true);
        return questionRepository.saveAndFlush(entity).toModel();
    }

    /**
     * 局部更新：参数为 {@code null} 表示保持原值
     */
    @Transactional
    public SuggestedQuestion update(String id, String label, String question, String icon,
                                    Integer sortOrder, Boolean enabled) {
        SuggestedQuestionEntity entity = requireEntity(id);
        if (label != null) {
            entity.setLabel(requireText(label, "展示文本不能为空", LABEL_MAX_LENGTH));
        }
        if (question != null) {
            entity.setQuestion(requireText(question, "问题内容不能为空", QUESTION_MAX_LENGTH));
        }
        if (icon != null) {
            entity.setIcon(normalizeIcon(icon));
        }
        if (sortOrder != null) {
            entity.setSortOrder(sortOrder);
        }
        if (enabled != null) {
            entity.setEnabled(enabled);
        }
        return questionRepository.save(entity).toModel();
    }

    @Transactional
    public void delete(String id) {
        SuggestedQuestionEntity entity = requireEntity(id);
        questionRepository.delete(entity);
    }

    private SuggestedQuestionEntity requireEntity(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("问题 ID 不能为空");
        }
        return questionRepository.findById(id.trim())
                .orElseThrow(() -> new IllegalArgumentException("推荐问题不存在：" + id));
    }

    private int nextSortOrder() {
        return questionRepository.findAllByOrderBySortOrderAscCreatedAtAsc().stream()
                .mapToInt(SuggestedQuestionEntity::getSortOrder)
                .max()
                .orElse(0) + SORT_STEP;
    }

    private static String normalizeIcon(String icon) {
        if (icon == null || icon.isBlank()) {
            return SuggestedQuestionEntity.DEFAULT_ICON;
        }
        String trimmed = icon.trim();
        if (trimmed.length() > ICON_MAX_LENGTH) {
            throw new IllegalArgumentException("图标名不能超过 " + ICON_MAX_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private static String requireText(String value, String message, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException("内容长度不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }
}

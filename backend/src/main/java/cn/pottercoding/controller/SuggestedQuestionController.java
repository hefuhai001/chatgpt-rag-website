package cn.pottercoding.controller;

import cn.pottercoding.model.SuggestedQuestion;
import cn.pottercoding.service.SuggestedQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户端 - 问答页"试试问"推荐问题（只读）。
 * 内容由后台 {@code /api/admin/suggested-questions} 维护。
 */
@RestController
@RequestMapping("/api/rag/suggested-questions")
@RequiredArgsConstructor
public class SuggestedQuestionController {

    private final SuggestedQuestionService suggestedQuestionService;

    /**
     * 启用的推荐问题，按排序值升序
     */
    @GetMapping
    public List<SuggestedQuestion> list() {
        return suggestedQuestionService.listEnabled();
    }
}

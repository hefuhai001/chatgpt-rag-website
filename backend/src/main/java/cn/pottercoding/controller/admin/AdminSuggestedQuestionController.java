package cn.pottercoding.controller.admin;

import cn.pottercoding.model.SuggestedQuestion;
import cn.pottercoding.service.SuggestedQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 后台 - 问答页"试试问"推荐问题管理。
 * <p>
 * 新建 / 编辑 / 隐藏 / 排序 / 删除后前端刷新即可生效，不需要改代码重新发布。
 */
@RestController
@RequestMapping("/api/admin/suggested-questions")
@RequiredArgsConstructor
public class AdminSuggestedQuestionController {

    private final SuggestedQuestionService suggestedQuestionService;

    /**
     * 全部推荐问题（含已隐藏的）
     */
    @GetMapping
    public List<SuggestedQuestion> list() {
        return suggestedQuestionService.listAll();
    }

    /**
     * 新建：请求体 {"label":"产品保修期","question":"产品保修期是多久？","icon":"shield-check","sortOrder":10}
     */
    @PostMapping
    public SuggestedQuestion create(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        return suggestedQuestionService.create(
                asText(payload.get("label")),
                asText(payload.get("question")),
                asText(payload.get("icon")),
                asInt(payload.get("sortOrder")));
    }

    /**
     * 局部更新：只传需要修改的字段；enabled=false 表示前台隐藏
     */
    @PatchMapping("/{id}")
    public SuggestedQuestion update(@PathVariable String id,
                                    @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        return suggestedQuestionService.update(
                id,
                asText(payload.get("label")),
                asText(payload.get("question")),
                asText(payload.get("icon")),
                asInt(payload.get("sortOrder")),
                asBoolean(payload.get("enabled")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(@PathVariable String id) {
        suggestedQuestionService.delete(id);
        return ResponseEntity.ok(Map.of("message", "推荐问题已删除"));
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }

    private static Integer asInt(Object value) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(value.toString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("排序值必须是整数");
        }
    }

    private static Boolean asBoolean(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        String text = value.toString().trim();
        if (text.isEmpty()) {
            return null;
        }
        return Boolean.parseBoolean(text);
    }
}

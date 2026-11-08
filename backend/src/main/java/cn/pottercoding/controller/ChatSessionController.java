package cn.pottercoding.controller;

import cn.pottercoding.auth.CurrentUserId;
import cn.pottercoding.model.ChatMessage;
import cn.pottercoding.model.ChatSession;
import cn.pottercoding.service.ChatHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 会话与对话记录接口。
 * 用户身份来自登录令牌，不再从请求参数里读取，且每个操作都会校验会话归属；
 * 校验失败统一由 GlobalExceptionHandler 转成 400。
 */
@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class ChatSessionController {

    private final ChatHistoryService chatHistoryService;

    /**
     * 当前登录用户的会话列表（按最后活跃时间倒序）
     */
    @GetMapping
    public List<ChatSession> list(@CurrentUserId String userId) {
        return chatHistoryService.listSessions(userId);
    }

    /**
     * 新建会话：{"title": "可选"}
     */
    @PostMapping
    public ChatSession create(@CurrentUserId String userId,
                              @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> map = body == null ? Map.of() : body;
        return chatHistoryService.createSession(userId, asText(map.get("title")));
    }

    /**
     * 会话内的全部消息（时间正序），只允许访问自己的会话
     */
    @GetMapping("/{id}/messages")
    public List<ChatMessage> messages(@CurrentUserId String userId, @PathVariable String id) {
        return chatHistoryService.listMessages(id, userId);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(@CurrentUserId String userId,
                                                      @PathVariable String id) {
        chatHistoryService.deleteSession(id, userId);
        return ResponseEntity.ok(Map.of("message", "已删除"));
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }
}

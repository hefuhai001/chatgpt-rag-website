package cn.pottercoding.controller;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 会话与对话记录接口
 */
@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class ChatSessionController {

    private final ChatHistoryService chatHistoryService;

    /**
     * 某用户的会话列表（按最后活跃时间倒序）
     */
    @GetMapping
    public ResponseEntity<?> list(@RequestParam("userId") String userId) {
        try {
            List<ChatSession> sessions = chatHistoryService.listSessions(userId);
            return ResponseEntity.ok(sessions);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * 新建会话：{"userId": "...", "title": "可选"}
     */
    @PostMapping
    public ResponseEntity<?> create(@RequestBody Map<String, Object> body) {
        try {
            return ResponseEntity.ok(chatHistoryService.createSession(
                    asText(body.get("userId")),
                    asText(body.get("title"))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * 会话内的全部消息（时间正序）
     */
    @GetMapping("/{id}/messages")
    public ResponseEntity<?> messages(@PathVariable String id) {
        try {
            List<ChatMessage> messages = chatHistoryService.listMessages(id);
            return ResponseEntity.ok(messages);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable String id) {
        try {
            chatHistoryService.deleteSession(id);
            return ResponseEntity.ok(Map.of("message", "已删除"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }
}

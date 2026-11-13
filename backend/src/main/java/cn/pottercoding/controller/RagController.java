package cn.pottercoding.controller;

import cn.pottercoding.auth.CurrentUserId;
import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.model.KnowledgeBase;
import cn.pottercoding.model.RagAnswer;
import cn.pottercoding.service.RagService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户端 - 知识库问答接口（只读知识库/文档列表 + 流式问答）。
 * 文档上传 / 删除 / 清空在后台 {@code /api/admin/kbs/{kbId}/documents}。
 * 校验失败直接抛异常，由 GlobalExceptionHandler 统一转成 {"message": "..."}（SSE 流内异常除外）。
 */
@RestController
@RequestMapping("/api/rag")
public class RagController {

    /**
     * SSE 连接超时（毫秒），需大于一次完整回答的生成耗时
     */
    private static final long SSE_TIMEOUT_MS = 5 * 60 * 1000L;

    private final RagService ragService;

    private final ThreadPoolTaskExecutor sseExecutor;

    public RagController(RagService ragService,
                         @Qualifier("sseExecutor") ThreadPoolTaskExecutor sseExecutor) {
        this.ragService = ragService;
        this.sseExecutor = sseExecutor;
    }

    /**
     * 可选的知识库列表（问答页的知识库选择器）。
     */
    @GetMapping("/kbs")
    public List<KnowledgeBase> listKnowledgeBases() {
        return ragService.listKnowledgeBases();
    }

    /**
     * 已入库文档列表（只读）。不传 kbId 时返回全部知识库的文档，用于侧边栏统计。
     */
    @GetMapping("/documents")
    public List<DocumentMeta> listDocuments(@RequestParam(required = false) String kbId) {
        if (kbId == null || kbId.isBlank()) {
            return ragService.listAllDocuments();
        }
        return ragService.listDocuments(kbId);
    }

    /**
     * RAG 问答接口（SSE 流式）。
     * 请求体：{"question": "...", "sessionId": "可选", "kbIds": ["可选"]}；
     * 用户身份取自登录令牌，不再由请求体指定。kbIds 为空时检索默认知识库。
     * 响应为 text/event-stream，事件序列：
     * start -> delta（多次，data 为 {"content":"增量文本"}）-> done（data 为 {"refsCount":n,"refs":[...]}）
     * 出错时发送 error 事件（data 为 {"message":"..."}）后结束。
     */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@CurrentUserId String userId,
                                 @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> map = body == null ? Map.of() : body;
        Object question = map.get("question");
        if (question == null || question.toString().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "question 不能为空");
        }
        String sessionId = asText(map.get("sessionId"));
        List<String> kbIds = parseKbIds(map);

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        sseExecutor.execute(() -> {
            try {
                send(emitter, "start", Map.of("sessionId", sessionId == null ? "" : sessionId));
                RagAnswer answer = ragService.chatStream(question.toString(), sessionId, userId, kbIds,
                        delta -> send(emitter, "delta", Map.of("content", delta)));
                Map<String, Object> done = new LinkedHashMap<>();
                done.put("refsCount", answer.refs().size());
                done.put("refs", answer.refs());
                send(emitter, "done", done);
                emitter.complete();
            } catch (ClientGoneException e) {
                // 客户端已断开或 emitter 已结束，不再发送错误事件
                emitter.complete();
            } catch (Exception e) {
                sendQuietly(emitter, "error", Map.of("message", messageOf(e)));
                emitter.complete();
            }
        });
        return emitter;
    }

    /**
     * RAG 问答接口（非流式，兼容旧调用方），返回纯文本答案。
     */
    @PostMapping("/chat")
    public String chat(@CurrentUserId String userId, @RequestBody Map<String, Object> map) throws Exception {
        Object question = map.get("question");
        if (question == null || question.toString().isBlank()) {
            throw new IllegalArgumentException("question 不能为空");
        }
        return ragService.chat(question.toString(), asText(map.get("sessionId")), userId, parseKbIds(map)).answer();
    }

    /**
     * 解析参与检索的知识库 ID：优先 kbIds 数组，其次单个 kbId 字段
     */
    private static List<String> parseKbIds(Map<String, Object> map) {
        Object raw = map.get("kbIds");
        if (raw instanceof List<?> list) {
            List<String> ids = list.stream()
                    .filter(item -> item != null && !item.toString().isBlank())
                    .map(Object::toString)
                    .toList();
            return ids.isEmpty() ? null : ids;
        }
        String single = asText(map.get("kbId"));
        if (single == null || single.isBlank()) {
            return null;
        }
        return List.of(single);
    }

    private static void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            throw new ClientGoneException(e);
        }
    }

    /**
     * 客户端断开或连接已结束时抛出，用于中断后续的模型调用
     */
    private static final class ClientGoneException extends RuntimeException {
        ClientGoneException(Throwable cause) {
            super(cause);
        }
    }

    private static void sendQuietly(SseEmitter emitter, String name, Object data) {
        try {
            send(emitter, name, data);
        } catch (RuntimeException ignored) {
            // 连接已断开，忽略
        }
    }

    private static String messageOf(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? "服务暂时不可用，请稍后重试" : message;
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }
}

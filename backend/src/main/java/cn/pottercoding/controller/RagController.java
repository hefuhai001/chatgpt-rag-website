package cn.pottercoding.controller;

import cn.pottercoding.auth.CurrentUserId;
import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.model.RagAnswer;
import cn.pottercoding.service.RagService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 文档管理与问答接口。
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
     * 兼容原有接口：按服务器本地路径导入 PDF
     */
    @GetMapping("/import")
    public String importDocument(@RequestParam("path") String pdfPath) throws Exception {
        DocumentMeta meta = ragService.importPdfByPath(pdfPath);
        return "PDF初始化完成：" + meta.fileName() + "，共 " + meta.chunkCount() + " 个分块已存入Milvus！";
    }

    /**
     * 浏览器上传 PDF 文档
     */
    @PostMapping("/documents")
    public DocumentMeta uploadDocument(@RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要上传的文件");
        }
        String fileName = StringUtils.cleanPath(
                Objects.requireNonNull(file.getOriginalFilename(), "文件名不能为空"));
        if (!fileName.toLowerCase().endsWith(".pdf")) {
            throw new IllegalArgumentException("仅支持 PDF 文件");
        }
        try (InputStream in = file.getInputStream()) {
            return ragService.importPdf(in, fileName, file.getSize());
        }
    }

    /**
     * 已入库文档列表
     */
    @GetMapping("/documents")
    public List<DocumentMeta> listDocuments() {
        return ragService.listDocuments();
    }

    /**
     * 删除单个文档
     */
    @DeleteMapping("/documents/{id}")
    public ResponseEntity<Map<String, String>> deleteDocument(@PathVariable String id) {
        ragService.deleteDocument(id);
        return ResponseEntity.ok(Map.of("message", "已删除"));
    }

    /**
     * 清空知识库
     */
    @DeleteMapping("/documents")
    public ResponseEntity<Map<String, String>> clearDocuments() {
        ragService.clearDocuments();
        return ResponseEntity.ok(Map.of("message", "知识库已清空"));
    }

    /**
     * RAG 问答接口（SSE 流式）。
     * 请求体：{"question": "...", "sessionId": "可选"}；用户身份取自登录令牌，不再由请求体指定。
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

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        sseExecutor.execute(() -> {
            try {
                send(emitter, "start", Map.of("sessionId", sessionId == null ? "" : sessionId));
                RagAnswer answer = ragService.chatStream(question.toString(), sessionId, userId,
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
        return ragService.chat(question.toString(), asText(map.get("sessionId")), userId).answer();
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

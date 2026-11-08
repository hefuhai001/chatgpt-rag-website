package cn.pottercoding.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * 接口层统一异常出口：所有 JSON 接口的错误响应都是 {"message": "..."}，
 * 业务代码直接抛 IllegalArgumentException 即可，不需要在每个 Controller 里 try/catch。
 * <p>
 * SSE 接口（/api/rag/chat/stream）在流建立后产生的异常不走这里，而是以 error 事件下发。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务校验失败（如参数为空、会话不属于当前用户）
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException e) {
        return json(400, messageOf(e));
    }

    /**
     * 请求体不是合法 JSON 或类型不匹配
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleUnreadableBody(HttpMessageNotReadableException e) {
        return json(400, "请求体格式不正确");
    }

    /**
     * 上传文件超过 spring.servlet.multipart.max-file-size
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleUploadTooLarge(MaxUploadSizeExceededException e) {
        return json(413, "文件超过大小限制（单文件最大 50MB）");
    }

    /**
     * 兜底：保留 Spring 自带异常的状态码（400、404、405 等），其余按 500 处理并记录日志
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleUnexpected(Exception e) {
        if (e instanceof ResponseStatusException statusException) {
            String reason = statusException.getReason();
            return json(statusException.getStatusCode().value(),
                    reason == null || reason.isBlank() ? messageOf(e) : reason);
        }
        if (e instanceof ErrorResponse errorResponse) {
            return json(errorResponse.getStatusCode().value(), messageOf(e));
        }
        log.error("未处理的接口异常", e);
        return json(500, messageOf(e));
    }

    /**
     * 显式指定 JSON：SSE 接口的请求头是 Accept: text/event-stream，
     * 不预设类型会触发内容协商失败（406）。
     */
    private static ResponseEntity<Map<String, String>> json(int status, String message) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("message", message));
    }

    private static String messageOf(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? "服务暂时不可用，请稍后重试" : message;
    }
}

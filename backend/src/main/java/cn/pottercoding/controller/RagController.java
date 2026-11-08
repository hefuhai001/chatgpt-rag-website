package cn.pottercoding.controller;

import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.service.RagService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/api/rag")
@RequiredArgsConstructor
public class RagController {
    private final RagService ragService;

    /**
     * 兼容原有接口：按服务器本地路径导入 PDF
     */
    @GetMapping("/import")
    public String importDocument(@RequestParam("path") String pdfPath) {
        try {
            DocumentMeta meta = ragService.importPdfByPath(pdfPath);
            return "PDF初始化完成：" + meta.fileName() + "，共 " + meta.chunkCount() + " 个分块已存入Milvus！";
        } catch (Exception e) {
            return "初始化失败：" + e.getMessage();
        }
    }

    /**
     * 浏览器上传 PDF 文档
     */
    @PostMapping("/documents")
    public ResponseEntity<?> uploadDocument(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "请选择要上传的文件"));
        }

        String fileName = StringUtils.cleanPath(Objects.requireNonNull(file.getOriginalFilename(), "文件名不能为空"));
        if (!fileName.toLowerCase().endsWith(".pdf")) {
            return ResponseEntity.badRequest().body(Map.of("message", "仅支持 PDF 文件"));
        }

        try (InputStream in = file.getInputStream()) {
            return ResponseEntity.ok(ragService.importPdf(in, fileName, file.getSize()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("message", "导入失败：" + e.getMessage()));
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
    public ResponseEntity<?> deleteDocument(@PathVariable String id) {
        try {
            ragService.deleteDocument(id);
            return ResponseEntity.ok(Map.of("message", "已删除"));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * 清空知识库
     */
    @DeleteMapping("/documents")
    public ResponseEntity<?> clearDocuments() {
        try {
            ragService.clearDocuments();
            return ResponseEntity.ok(Map.of("message", "知识库已清空"));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * RAG 问答接口。
     * 请求体：{"question": "...", "sessionId": "可选", "userId": "可选"}
     * 传 sessionId 时会把提问与回答写入 chat_message（会话需先通过 /api/sessions 创建）。
     */
    @PostMapping("/chat")
    public ResponseEntity<?> chat(@RequestBody Map<String, Object> map) {
        Object question = map.get("question");
        if (question == null || question.toString().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("message", "question 不能为空"));
        }
        try {
            return ResponseEntity.ok(ragService.chat(
                    question.toString(),
                    asText(map.get("sessionId")),
                    asText(map.get("userId"))).answer());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("message", e.getMessage()));
        }
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }
}

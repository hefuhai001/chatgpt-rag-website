package cn.pottercoding.controller.admin;

import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.service.RagService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 后台 - 知识库文档管理：上传（解析 + 分块 + 向量化）、列表、删除、清空。
 * <p>
 * 用户端只保留只读的 {@code GET /api/rag/documents}（侧边栏展示知识库规模），
 * 所有写操作都收敛到这里，需要 ADMIN 角色。
 */
@RestController
@RequestMapping("/api/admin/documents")
@RequiredArgsConstructor
public class AdminDocumentController {

    private final RagService ragService;

    @GetMapping
    public List<DocumentMeta> list() {
        return ragService.listDocuments();
    }

    /**
     * 上传 PDF 文档（表单字段名 file）
     */
    @PostMapping
    public DocumentMeta upload(@RequestParam("file") MultipartFile file) throws Exception {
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

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(@PathVariable String id) {
        ragService.deleteDocument(id);
        return ResponseEntity.ok(Map.of("message", "已删除"));
    }

    @DeleteMapping
    public ResponseEntity<Map<String, String>> clear() {
        ragService.clearDocuments();
        return ResponseEntity.ok(Map.of("message", "知识库已清空"));
    }
}

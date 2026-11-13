package cn.pottercoding.controller.admin;

import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.service.KbService;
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
 * 所有操作都限定在 {@code /api/admin/kbs/{kbId}/documents} 下的某个知识库；
 * 旧的 {@code /api/admin/documents} 接口保留为「默认知识库」的快捷入口，便于老前端平滑升级。
 * 用户端只保留只读的 {@code GET /api/rag/documents}（侧边栏展示知识库规模）。
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminDocumentController {

    private final RagService ragService;

    private final KbService kbService;

    // ------------------------------------------------------------------
    // 多知识库接口
    // ------------------------------------------------------------------

    @GetMapping("/kbs/{kbId}/documents")
    public List<DocumentMeta> list(@PathVariable String kbId) {
        return ragService.listDocuments(kbId);
    }

    /**
     * 上传 PDF 文档（表单字段名 file）
     */
    @PostMapping("/kbs/{kbId}/documents")
    public DocumentMeta upload(@PathVariable String kbId,
                               @RequestParam("file") MultipartFile file) throws Exception {
        return doUpload(kbId, file);
    }

    @DeleteMapping("/kbs/{kbId}/documents/{docId}")
    public ResponseEntity<Map<String, String>> delete(@PathVariable String kbId,
                                                      @PathVariable String docId) {
        ragService.deleteDocument(kbId, docId);
        return ResponseEntity.ok(Map.of("message", "已删除"));
    }

    @DeleteMapping("/kbs/{kbId}/documents")
    public ResponseEntity<Map<String, String>> clear(@PathVariable String kbId) {
        ragService.clearDocuments(kbId);
        return ResponseEntity.ok(Map.of("message", "知识库已清空"));
    }

    // ------------------------------------------------------------------
    // 兼容旧接口：默认落到「默认知识库」
    // ------------------------------------------------------------------

    /**
     * @deprecated 使用 {@code GET /api/admin/kbs/{kbId}/documents}
     */
    @Deprecated
    @GetMapping("/documents")
    public List<DocumentMeta> listDefault() {
        return ragService.listDocuments(kbService.defaultKbId());
    }

    /**
     * @deprecated 使用 {@code POST /api/admin/kbs/{kbId}/documents}
     */
    @Deprecated
    @PostMapping("/documents")
    public DocumentMeta uploadDefault(@RequestParam("file") MultipartFile file) throws Exception {
        return doUpload(kbService.defaultKbId(), file);
    }

    /**
     * @deprecated 使用 {@code DELETE /api/admin/kbs/{kbId}/documents/{docId}}
     */
    @Deprecated
    @DeleteMapping("/documents/{docId}")
    public ResponseEntity<Map<String, String>> deleteDefault(@PathVariable String docId) {
        ragService.deleteDocument(kbService.defaultKbId(), docId);
        return ResponseEntity.ok(Map.of("message", "已删除"));
    }

    /**
     * @deprecated 使用 {@code DELETE /api/admin/kbs/{kbId}/documents}
     */
    @Deprecated
    @DeleteMapping("/documents")
    public ResponseEntity<Map<String, String>> clearDefault() {
        ragService.clearDocuments(kbService.defaultKbId());
        return ResponseEntity.ok(Map.of("message", "知识库已清空"));
    }

    private DocumentMeta doUpload(String kbId, MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要上传的文件");
        }
        String fileName = StringUtils.cleanPath(
                Objects.requireNonNull(file.getOriginalFilename(), "文件名不能为空"));
        if (!fileName.toLowerCase().endsWith(".pdf")) {
            throw new IllegalArgumentException("仅支持 PDF 文件");
        }
        try (InputStream in = file.getInputStream()) {
            return ragService.importPdf(kbId, in, fileName, file.getSize());
        }
    }
}

package cn.pottercoding.controller.admin;

import cn.pottercoding.model.KnowledgeBase;
import cn.pottercoding.service.KbService;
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
 * 后台 - 知识库管理：列表、新建、改名、删除。
 * <p>
 * 一个知识库对应 Milvus 里的一个集合；新建时会同步建集合并缓存就绪状态。
 * 文档的上传 / 删除见 {@link AdminDocumentController}。
 */
@RestController
@RequestMapping("/api/admin/kbs")
@RequiredArgsConstructor
public class AdminKbController {

    private final KbService kbService;

    @GetMapping
    public List<KnowledgeBase> list() {
        return kbService.list();
    }

    /**
     * 新建知识库：请求体 {"name":"产品手册","description":"可选","chunkStrategy":"可选"}
     * chunkStrategy 取 fixed / paragraph / semantic，不传表示跟随全局 rag.chunk-strategy
     */
    @PostMapping
    public KnowledgeBase create(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        return kbService.create(asText(payload.get("name")), asText(payload.get("description")),
                asText(payload.get("chunkStrategy")));
    }

    /**
     * 修改展示名、说明与分块策略（集合名不可改）。
     * 分块策略变更只对之后上传的文档生效，已入库文档需要重新上传才会重算。
     */
    @PatchMapping("/{kbId}")
    public KnowledgeBase update(@PathVariable String kbId,
                                @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        return kbService.update(kbId, asText(payload.get("name")), asText(payload.get("description")),
                asText(payload.get("chunkStrategy")));
    }

    /**
     * 删除知识库：会同时 dropCollection，不可恢复
     */
    @DeleteMapping("/{kbId}")
    public ResponseEntity<Map<String, String>> delete(@PathVariable String kbId) {
        kbService.delete(kbId);
        return ResponseEntity.ok(Map.of("message", "知识库已删除"));
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }
}

package cn.pottercoding.controller.admin;

import cn.pottercoding.service.chunk.ChunkingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 后台 - 分块策略元数据：给知识库表单渲染下拉框用。
 * <p>
 * 同时返回全局默认策略，前端可展示"跟随全局（paragraph）"这类提示。
 */
@RestController
@RequestMapping("/api/admin/chunk-strategies")
@RequiredArgsConstructor
public class AdminChunkStrategyController {

    private final ChunkingService chunkingService;

    @GetMapping
    public Map<String, Object> list() {
        List<Map<String, String>> strategies = chunkingService.strategies().stream()
                .map(strategy -> {
                    Map<String, String> item = new LinkedHashMap<>();
                    item.put("code", strategy.name());
                    item.put("label", strategy.label());
                    item.put("description", strategy.description());
                    return item;
                })
                .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("global", chunkingService.globalStrategy());
        result.put("strategies", strategies);
        return result;
    }
}

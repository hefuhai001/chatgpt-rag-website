package cn.pottercoding.service.chunk;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分块策略选择与降级。
 * <p>
 * 优先级：知识库配置的 {@code chunk_strategy} → 全局 {@code rag.chunk-strategy} → fixed。
 * 任何一步失效（配置了未知策略、策略执行抛异常）都会在日志里留痕并回退到 fixed，
 * 保证"改配置就能换策略、出问题立刻回退"，不需要改代码或重启后才发现问题。
 */
@Slf4j
@Service
public class ChunkingService {

    private final Map<String, ChunkStrategy> strategyMap;

    private final List<ChunkStrategy> ordered;

    private final String configuredStrategy;

    public ChunkingService(List<ChunkStrategy> strategies,
                           @Value("${rag.chunk-strategy:fixed}") String configuredStrategy) {
        Map<String, ChunkStrategy> map = new LinkedHashMap<>();
        for (ChunkStrategyName name : ChunkStrategyName.all()) {
            strategies.stream()
                    .filter(strategy -> name.code().equals(strategy.name()))
                    .findFirst()
                    .ifPresent(strategy -> map.put(name.code(), strategy));
        }
        // 兜底：扩展的自定义策略（不在枚举里）也允许按 name 使用
        strategies.forEach(strategy -> map.putIfAbsent(strategy.name(), strategy));
        this.strategyMap = Map.copyOf(map);
        this.ordered = new ArrayList<>(map.values());
        this.configuredStrategy = normalizeOrFixed(configuredStrategy, "全局配置 rag.chunk-strategy");
        log.info("分块策略已就绪：全局默认 {}，可选 {}", this.configuredStrategy, map.keySet());
    }

    /**
     * 全局默认策略编码
     */
    public String globalStrategy() {
        return configuredStrategy;
    }

    /**
     * 解析某个知识库实际生效的策略：知识库未配置（空串）时跟随全局
     */
    public String resolve(String kbStrategy) {
        if (kbStrategy == null || kbStrategy.isBlank()) {
            return configuredStrategy;
        }
        return normalizeOrFixed(kbStrategy, "知识库分块策略配置");
    }

    /**
     * 可在后台下拉框里选择的策略（按固定顺序）
     */
    public List<ChunkStrategy> strategies() {
        return List.copyOf(ordered);
    }

    /**
     * 执行分块，失败自动回退 fixed
     *
     * @param kbStrategy 知识库上的策略配置，空串表示跟随全局
     */
    public List<String> split(String text, String kbStrategy, ChunkOptions options) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String name = resolve(kbStrategy);
        List<String> chunks = trySplit(name, text, options);
        if (chunks != null) {
            return chunks;
        }
        if (!ChunkStrategyName.FIXED.code().equals(name)) {
            log.warn("分块策略 {} 不可用（或未产出内容），本次回退到 fixed", name);
            List<String> fallback = trySplit(ChunkStrategyName.FIXED.code(), text, options);
            if (fallback != null) {
                return fallback;
            }
        }
        throw new IllegalStateException("分块失败：固定分块策略同样没有产出内容");
    }

    private List<String> trySplit(String name, String text, ChunkOptions options) {
        ChunkStrategy strategy = strategyMap.get(name);
        if (strategy == null) {
            return null;
        }
        try {
            List<String> chunks = strategy.split(text, options);
            return chunks == null || chunks.isEmpty() ? null : chunks;
        } catch (RuntimeException e) {
            log.warn("分块策略 {} 执行失败：{}", name, e.getMessage());
            return null;
        }
    }

    /**
     * 编码规范化：非法值回退 fixed，并记录原始配置便于排查
     */
    private String normalizeOrFixed(String code, String source) {
        if (code == null || code.isBlank()) {
            return ChunkStrategyName.FIXED.code();
        }
        return ChunkStrategyName.parse(code)
                .map(ChunkStrategyName::code)
                .orElseGet(() -> {
                    log.warn("{} 无效：{}，已按 fixed 处理（可选值 fixed / paragraph / semantic）", source, code);
                    return ChunkStrategyName.FIXED.code();
                });
    }
}

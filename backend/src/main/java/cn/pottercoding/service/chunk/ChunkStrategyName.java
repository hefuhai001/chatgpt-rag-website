package cn.pottercoding.service.chunk;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 分块策略枚举：既是策略的稳定编码（入库到 {@code rag_knowledge_base.chunk_strategy}），
 * 也是后台下拉框的展示来源。
 * <p>
 * 空字符串表示"跟随全局配置"（{@code rag.chunk-strategy}），这样单个知识库可以不写死策略。
 */
public enum ChunkStrategyName {

    FIXED("fixed", "固定分块",
            "按 token 预算切分，块间保留重叠；对任何文档都稳定，作为兜底策略"),

    PARAGRAPH("paragraph", "段落分块",
            "优先按段落 / 标题边界切分，每块带上所属标题；块更短更聚焦，适合说明书类文档"),

    SEMANTIC("semantic", "语义分块",
            "比较相邻句子的向量相似度，在语义断裂处切分；效果更细但入库时要多调用向量模型");

    private final String code;

    private final String label;

    private final String description;

    ChunkStrategyName(String code, String label, String description) {
        this.code = code;
        this.label = label;
        this.description = description;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    /**
     * 按编码查策略（大小写不敏感）
     */
    public static Optional<ChunkStrategyName> parse(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(item -> item.code.equals(normalized))
                .findFirst();
    }

    /**
     * 规范化知识库上的策略配置：空值原样返回（表示跟随全局），非法值直接报错。
     * <p>
     * 只允许收窄到已知策略，避免写进数据库后分块时才暴露问题。
     */
    public static String normalize(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        return parse(code)
                .map(ChunkStrategyName::code)
                .orElseThrow(() -> new IllegalArgumentException(
                        "不支持的分块策略：" + code.trim() + "，可选值 fixed / paragraph / semantic（留空表示跟随全局）"));
    }

    public static List<ChunkStrategyName> all() {
        return List.of(values());
    }
}

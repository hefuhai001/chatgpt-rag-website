package cn.pottercoding.service.chunk;

import java.util.List;

/**
 * 文本分块策略。每种实现都是一个 Spring Bean，由 {@link ChunkingService} 按名称选择。
 * <p>
 * 约定：实现应返回按原文顺序排列的块，且每块都满足 {@code ChunkOptions#chunkTokens} 预算；
 * 抛异常是允许的 —— 调用方会把异常当作"该策略不可用"，自动回退到 fixed。
 */
public interface ChunkStrategy {

    /**
     * 策略编码，与 {@link ChunkStrategyName#code()} 一致
     */
    String name();

    /**
     * 中文展示名
     */
    String label();

    /**
     * 一句话说明，用于后台提示
     */
    String description();

    /**
     * 执行分块
     *
     * @param text    原始文本（已由 PDF 解析得到）
     * @param options 预算与向量模型信息
     * @return 分块结果；空文本返回空列表
     */
    List<String> split(String text, ChunkOptions options);
}

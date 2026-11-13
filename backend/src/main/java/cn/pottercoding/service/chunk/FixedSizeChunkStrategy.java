package cn.pottercoding.service.chunk;

import cn.pottercoding.utils.TextSplitterUtil;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 固定分块：沿用原有实现（token 预算 + 句子优先 + 12% 重叠）。
 * <p>
 * 这是始终可用的兜底策略：其它策略报错或未配置时都会回退到这里。
 */
@Component
public class FixedSizeChunkStrategy implements ChunkStrategy {

    @Override
    public String name() {
        return ChunkStrategyName.FIXED.code();
    }

    @Override
    public String label() {
        return ChunkStrategyName.FIXED.label();
    }

    @Override
    public String description() {
        return ChunkStrategyName.FIXED.description();
    }

    @Override
    public List<String> split(String text, ChunkOptions options) {
        return TextSplitterUtil.splitText(text, options.chunkTokens(), options.overlapRatio());
    }
}

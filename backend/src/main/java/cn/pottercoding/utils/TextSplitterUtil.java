package cn.pottercoding.utils;

import java.util.ArrayList;
import java.util.List;

public class TextSplitterUtil {

    /**
     * 文本分块（固定长度，无重叠）
     *
     * @param text      原始文本
     * @param chunkSize 每块大小
     * @return 分块后的文本列表
     */
    public static List<String> splitText(String text, int chunkSize) {
        List<String> chunks = new ArrayList<>();
        int length = text.length();
        int start = 0;

        while (start < length) {
            int end = Math.min(start + chunkSize, length);
            chunks.add(text.substring(start, end).trim());
            start = end;
        }
        return chunks;
    }

    // 默认分块大小：512字符
    public static List<String> splitText(String text) {
        return splitText(text, 512);
    }
}

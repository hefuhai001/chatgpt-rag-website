package cn.pottercoding.model;

import java.util.List;

/**
 * 一次 RAG 问答的结果：答案 + 命中的知识库片段
 */
public record RagAnswer(
        String answer,
        List<String> refs
) {
}

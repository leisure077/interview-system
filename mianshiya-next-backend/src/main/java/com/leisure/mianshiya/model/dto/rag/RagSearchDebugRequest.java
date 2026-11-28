package com.leisure.mianshiya.model.dto.rag;

import lombok.Data;

import java.io.Serializable;

/**
 * RAG 检索调试请求（评测回归集 / 排查检索质量用）
 */
@Data
public class RagSearchDebugRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 检索 query
     */
    private String query;

    /**
     * 排除的题目 id（模拟「当前题」场景，可空）
     */
    private Long excludeQuestionId;
}

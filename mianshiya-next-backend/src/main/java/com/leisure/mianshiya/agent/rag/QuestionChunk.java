package com.leisure.mianshiya.agent.rag;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 题目切片：RAG 索引的最小单元。
 */
@Data
@AllArgsConstructor
public class QuestionChunk {

    private Long questionId;

    private String title;

    private String tags;

    /**
     * TITLE / CONTENT / ANSWER / ANALYSIS
     */
    private String chunkType;

    private String chunkText;
}

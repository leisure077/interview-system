package com.leisure.mianshiya.agent.rag;

import lombok.Data;

/**
 * 检索命中片段。
 */
@Data
public class RagHit {

    private Long questionId;

    private String title;

    private String chunkType;

    private String chunkText;

    private double score;

    private boolean currentQuestion;

    /**
     * 给模型看的引用文本：带上来源，便于回答里注明出处
     */
    public String toCitation() {
        return "【题目 " + questionId + "：" + (title == null ? "" : title) + "｜" + chunkType + "】" + chunkText;
    }
}

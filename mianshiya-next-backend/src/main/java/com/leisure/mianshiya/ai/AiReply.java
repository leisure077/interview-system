package com.leisure.mianshiya.ai;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 一次生成的返回。
 */
@Data
@AllArgsConstructor
public class AiReply {

    /**
     * 生成的正文（Markdown）
     */
    private String content;

    /**
     * 输入 token 数
     */
    private int inputTokens;

    /**
     * 输出 token 数
     */
    private int outputTokens;
}

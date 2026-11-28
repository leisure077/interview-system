package com.leisure.mianshiya.ai;

import lombok.Data;

import java.util.List;

/**
 * 一次生成的返回。
 * <p>
 * 保留三参构造是为了兼容现有调用点（{@code complete} 路径只关心正文与 token）；
 * 多轮工具调用路径用四参构造带上 {@link #toolCalls}。
 */
@Data
public class AiReply {

    /**
     * 生成的正文（Markdown）。模型请求工具调用时可为空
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

    /**
     * 模型请求的工具调用列表。为 null 或空表示这是最终答复，Harness 应结束本轮循环
     */
    private List<ToolCall> toolCalls;

    public AiReply() {
    }

    public AiReply(String content, int inputTokens, int outputTokens) {
        this(content, inputTokens, outputTokens, null);
    }

    public AiReply(String content, int inputTokens, int outputTokens, List<ToolCall> toolCalls) {
        this.content = content;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.toolCalls = toolCalls;
    }
}

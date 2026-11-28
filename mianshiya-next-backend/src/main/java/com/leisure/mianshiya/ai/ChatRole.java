package com.leisure.mianshiya.ai;

/**
 * 多轮对话的消息角色。
 * <p>
 * 对齐 OpenAI 兼容端点的 role 取值，provider 实现直接取 {@link #value()} 序列化即可。
 */
public enum ChatRole {

    SYSTEM,
    USER,
    ASSISTANT,
    /**
     * 工具返回结果：对应一条具体的 tool_call，由 {@link ChatMessage#getToolCallId()} 关联
     */
    TOOL;

    public String value() {
        return name().toLowerCase();
    }
}

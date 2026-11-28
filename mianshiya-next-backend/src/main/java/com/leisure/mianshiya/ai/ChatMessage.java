package com.leisure.mianshiya.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 多轮对话中的一条消息。
 * <ul>
 *   <li>{@code role=ASSISTANT} 且 {@code toolCalls} 非空：模型请求调用工具，此时 content 可为空</li>
 *   <li>{@code role=TOOL}：工具执行结果，必须带 {@code toolCallId} 与 {@code name}</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessage {

    private ChatRole role;

    private String content;

    /**
     * role=ASSISTANT 时：模型请求的工具调用列表
     */
    private List<ToolCall> toolCalls;

    /**
     * role=TOOL 时：对应回答的那条 tool_call 的 id
     */
    private String toolCallId;

    /**
     * role=TOOL 时：工具名
     */
    private String name;

    /**
     * 该条消息的 token 数（可选，用于记账与上下文裁剪）
     */
    private Integer tokens;

    /**
     * 会话内顺序号（落库主键的一部分，由 {@code AgentSession#addMessage} 分配）
     */
    private Integer seq;

    /**
     * 客户端消息 id（仅用户消息），用于请求幂等
     */
    private String clientMsgId;

    /**
     * 消息状态：STREAMING / DONE / FAILED
     */
    private String status;
}

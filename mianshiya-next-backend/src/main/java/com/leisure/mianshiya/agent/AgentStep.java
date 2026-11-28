package com.leisure.mianshiya.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 循环中的一个事件，流式推给前端（也可落审计日志）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentStep {

    /** 会话内步骤序号（落库与前端时间线排序） */
    private Integer seq;

    private AgentStepKind kind;

    /** 内容摘要：模型输出 / 工具入参 / 工具返回 */
    private String content;

    /** kind 为 TOOL_* 时的工具名 */
    private String toolName;

    /** 该步耗时（模型调用耗时等） */
    private long costMs;
}

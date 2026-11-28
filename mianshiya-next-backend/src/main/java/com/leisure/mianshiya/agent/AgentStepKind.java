package com.leisure.mianshiya.agent;

/**
 * 循环中一步的类型，前端据此渲染「模型思考 / 正在调用工具 / 工具返回」。
 */
public enum AgentStepKind {

    /** 模型这一轮的输出：可能是思考摘要，也可能是请求工具调用的意图 */
    MODEL,
    /** Harness 即将执行某个工具 */
    TOOL_CALL,
    /** 工具执行结果（observation） */
    TOOL_RESULT
}

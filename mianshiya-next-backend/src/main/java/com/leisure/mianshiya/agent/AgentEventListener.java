package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.AiReply;

/**
 * Agent 循环的事件回调。实现方把事件转成 SSE 推前端、或收集起来做断言（单测）。
 * 所有方法都是 default 空实现，按需覆写。
 */
public interface AgentEventListener {

    /** 每一步（模型输出 / 工具调用 / 工具返回）触发一次 */
    default void onStep(AgentStep step) {
    }

    /** 最终答复的流式增量（按块） */
    default void onAnswerDelta(String delta) {
    }

    /** 出错（步数超限、执行异常等） */
    default void onError(String message) {
    }

    /** 本轮结束，给出最终聚合结果 */
    default void onDone(AiReply reply) {
    }

    /**
     * 本轮预检索命中（SOLVE 会话每轮回答前系统自动检索，早于模型第一次调用）。
     * 实现方可用于 SSE 推送 / done meta 组装。
     */
    default void onRagHits(java.util.List<com.leisure.mianshiya.agent.rag.RagHit> hits) {
    }
}

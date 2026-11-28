package com.leisure.mianshiya.sentinel;

/**
 * Sentinel 限流熔断常量
 *
 *
 */
public interface SentinelConstant {

    /**
     * 分页获取题库列表接口限流
     */
    String listQuestionBankVOByPage = "listQuestionBankVOByPage";

    /**
     * 分页获取题目列表接口限流
     */
    String listQuestionVOByPage = "listQuestionVOByPage";

    /**
     * 题目 AI 讲解接口限流：按登录用户计数，一次生成要占模型额度，
     * 单 IP 配额挡不住同一台出口 NAT 后面的很多人
     */
    String questionAiExplain = "questionAiExplain";

    /**
     * Agent 对话接口限流：按登录用户计数，对话一次可能包含多轮模型 + 工具调用
     */
    String agentChat = "agentChat";
}

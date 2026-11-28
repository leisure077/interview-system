package com.leisure.mianshiya.agent;

/**
 * 会话类型：决定 Harness 装载哪套系统提示与循环策略。
 */
public enum AgentSessionType {

    /** AI 面试：Plan-and-Execute，多轮追问 + 结束评分 */
    INTERVIEW,
    /** AI 解题陪练：ReAct，引导式 + 工具（检索/运行代码） */
    SOLVE,
    /** 专项练习：AI 面试官按主题带练（自我介绍 / 项目介绍 / 面试押题等） */
    PRACTICE,
    /** 题库推荐：墨师帮用户检索题库、按需建库并引导进入练习 */
    BANK,
    /** 通用对话：PoC 验证用 */
    CHAT
}

package com.leisure.mianshiya.agent;

import lombok.Data;

/**
 * 创建会话请求。
 */
@Data
public class AgentCreateRequest {

    /**
     * 会话类型：INTERVIEW / SOLVE / BANK / CHAT
     */
    private AgentSessionType type;

    /**
     * 会话标题（面试岗位 / 题目名等），可选
     */
    private String title;

    /**
     * 关联题目 id（SOLVE 陪练必填）
     */
    private Long questionId;

    /**
     * 提示级别：0 只提示 / 1 给思路 / 2 关键步骤 / 3 直接看讲解
     */
    private Integer hintLevel;
}

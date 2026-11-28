package com.leisure.mianshiya.agent;

import lombok.Data;

/**
 * 发送消息请求体。
 */
@Data
public class AgentChatRequest {

    /**
     * 客户端消息 id（幂等键），重复提交不会重复扣额度
     */
    private String clientMsgId;

    /**
     * 用户消息正文
     */
    private String content;

    /**
     * 本轮提示级别，空则沿用会话默认值
     */
    private Integer hintLevel;
}

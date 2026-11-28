package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.ChatMessage;

import java.util.List;

/**
 * 会话存储抽象：Harness 只认这个接口，内存实现用于测试，MySQL 实现用于生产。
 */
public interface AgentSessionStore {

    /**
     * 创建一个新会话（已填好 id/用户/类型/状态），返回持久化后的会话
     */
    AgentSession create(AgentSession session);

    /**
     * 便捷创建：只关心用户 / 类型 / 标题时使用
     */
    default AgentSession create(long userId, AgentSessionType type, String title) {
        AgentSession session = new AgentSession();
        session.setUserId(userId);
        session.setType(type);
        session.setState(AgentSessionState.CREATED);
        session.setTitle(title);
        session.setHintLevel(0);
        return create(session);
    }

    /**
     * 读取会话并补齐消息历史；不存在返回 null
     */
    AgentSession get(String id);

    /**
     * 持久化会话：会话行 upsert + 追加尚未落库的消息。Harness 每轮结束调用一次。
     */
    void save(AgentSession session);

    /**
     * 逻辑删除会话
     */
    void delete(String id);

    /**
     * 分页查询用户的会话列表（按更新时间倒序）
     */
    List<AgentSession> listByUser(long userId, AgentSessionType type, long current, long pageSize);

    /**
     * 用户会话总数
     */
    long countByUser(long userId, AgentSessionType type);

    /**
     * 会话全部消息（按 seq 升序）
     */
    List<ChatMessage> listMessages(String sessionId);

    /**
     * 批量取会话最后一条对话消息的预览文本（key=sessionId，value=截断后的正文）。
     * 供历史列表显示「聊了什么」，没有消息的会话不在结果里。
     */
    java.util.Map<String, String> lastMessagePreviews(List<String> sessionIds);

    /**
     * 会话全部步骤（按 seq 升序）
     */
    List<AgentStep> listSteps(String sessionId);

    /**
     * 单条消息幂等写入（生成过程中增量更新助手消息用）
     */
    void saveMessage(String sessionId, ChatMessage message);

    /**
     * 按 clientMsgId 查用户消息，用于重复提交的幂等判断；不存在返回 null
     */
    ChatMessage findMessageByClientId(String sessionId, String clientMsgId);

    /**
     * 追加一条执行步骤
     */
    void appendStep(String sessionId, AgentStep step);
}

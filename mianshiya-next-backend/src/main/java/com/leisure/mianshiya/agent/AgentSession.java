package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.ChatMessage;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 一次 Agent 会话。
 * <p>
 * 内存字段（messages / stepCount）供 Harness 直接使用；落库相关字段（questionId / hintLevel /
 * provider / messageSeq 等）由 {@link com.leisure.mianshiya.agent.MysqlAgentSessionStore} 读写。
 * <p>
 * 消息列表用 synchronized 保护：单会话同一时刻只允许一个 loop 在跑（controller 层串行投递），
 * 但读侧（快照下发给模型）与写侧可能跨线程，加锁保证拿到一致快照。
 */
@Data
public class AgentSession {

    private String id;

    private long userId;

    private AgentSessionType type;

    private AgentSessionState state;

    private String title;

    /** 关联题目 id（陪练/面试题） */
    private Long questionId;

    /** 提示级别：0 只提示 ~ 3 直接看讲解 */
    private Integer hintLevel = 0;

    /** 会话配置快照（json） */
    private String configJson;

    /** 早期历史摘要（持久化；由 ContextSummarizer 在超过阈值时生成，固定放 System 位不被滑窗裁掉） */
    private String historySummary;

    /** 摘要已覆盖的消息条数：messages[0, summaryUpTo) 已进摘要，不再送入模型 */
    private int summaryUpTo;

    /** 生成方（mock/ark 等） */
    private String provider;

    /** 模型编码 */
    private String modelCode;

    /** 提示词版本 */
    private String promptVersion;

    private final List<ChatMessage> messages = new ArrayList<>();

    private int totalInputTokens;

    private int totalOutputTokens;

    /** 当前轮次已执行的步数（模型调用次数），用于步数上限熔断 */
    private int stepCount;

    /** 会话内消息序号游标，addMessage 时自增 */
    private int messageSeq;

    /** 已持久化到的消息序号，store.save 只追加更大序号 */
    private int persistedMessageSeq;

    /** 会话内步骤序号游标与持久化位点（步骤由监听器落库） */
    private int stepSeq;

    private int persistedStepSeq;

    /** 消息条数 */
    private int messageCount;

    /** 最近一次失败原因 */
    private String lastError;

    /**
     * 本轮确定性预检索的上下文片段（SOLVE 会话每轮回答前由 Harness 自动检索注入，
     * 不依赖模型自觉调用工具）。仅当前轮有效，不落库。
     */
    private String turnRagContext;

    /** 本轮预检索命中明细（供 done meta 组装引用来源），仅当前轮有效，不落库 */
    private java.util.List<com.leisure.mianshiya.agent.rag.RagHit> turnRagHits;

    private LocalDateTime lastMessageAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    public synchronized void addMessage(ChatMessage message) {
        if (message.getSeq() == null) {
            message.setSeq(++messageSeq);
        } else {
            messageSeq = Math.max(messageSeq, message.getSeq());
        }
        if (message.getStatus() == null) {
            message.setStatus("DONE");
        }
        messages.add(message);
        messageCount = Math.max(messageCount, messageSeq);
        lastMessageAt = LocalDateTime.now();
        touch();
    }

    public synchronized void addTokens(int inputTokens, int outputTokens) {
        this.totalInputTokens += inputTokens;
        this.totalOutputTokens += outputTokens;
        touch();
    }

    public synchronized List<ChatMessage> snapshotMessages() {
        return new ArrayList<>(messages);
    }

    /**
     * 分配下一个步骤序号（步骤流水落库与前端时间线排序）
     */
    public synchronized int nextStepSeq() {
        return ++stepSeq;
    }

    public synchronized void replaceMessages(List<ChatMessage> loaded) {
        messages.clear();
        messages.addAll(loaded);
        messageSeq = loaded.stream()
                .map(ChatMessage::getSeq)
                .filter(seq -> seq != null)
                .max(Integer::compareTo)
                .orElse(0);
        persistedMessageSeq = messageSeq;
        messageCount = loaded.size();
        if (!loaded.isEmpty()) {
            lastMessageAt = LocalDateTime.now();
        }
    }

    private void touch() {
        this.updatedAt = LocalDateTime.now();
    }
}

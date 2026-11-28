package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.exception.ThrowUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Agent 门面：封装会话生命周期与对话执行，供 Controller / 后续 MCP 调用。
 * <p>
 * 不直接暴露 {@link AgentLoop}：循环是引擎细节，门面负责「会话存在性 / 归属校验」等业务规则。
 */
@Slf4j
@Service
public class AgentService {

    private final AgentSessionStore sessionStore;
    private final AgentLoop agentLoop;

    @javax.annotation.Resource
    private com.leisure.mianshiya.mapper.AiSolveRecordMapper aiSolveRecordMapper;

    @javax.annotation.Resource
    private com.leisure.mianshiya.ai.AiProvider aiProvider;

    @javax.annotation.Resource
    private com.leisure.mianshiya.ai.AiProperties aiProperties;

    /** ES 未部署时为 null（Spring 可选注入），预检索自动跳过 */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.leisure.mianshiya.agent.rag.RagRetrievalService ragRetrievalService;

    private static final int PRE_RETRIEVE_QUERY_MAX = 200;

    private static final int PRE_RETRIEVE_SNIPPET_MAX = 400;

    public AgentService(AgentSessionStore sessionStore, AgentLoop agentLoop) {
        this.sessionStore = sessionStore;
        this.agentLoop = agentLoop;
    }

    public AgentSession createSession(long userId, AgentSessionType type, String title, Long questionId, Integer hintLevel) {
        AgentSession session = new AgentSession();
        session.setUserId(userId);
        session.setType(type == null ? AgentSessionType.CHAT : type);
        session.setState(AgentSessionState.CREATED);
        session.setTitle(title);
        session.setQuestionId(questionId);
        session.setHintLevel(hintLevel == null ? 0 : hintLevel);
        // 审计字段：记录本次会话实际使用的 provider / 模型 / 提示词版本，便于追溯与成本归因
        session.setProvider(aiProvider.providerName());
        session.setModelCode(aiProvider.modelCode());
        session.setPromptVersion(aiProperties.getPromptVersion());
        return sessionStore.create(session);
    }

    public AgentSession getSession(String id) {
        AgentSession session = sessionStore.get(id);
        ThrowUtils.throwIf(session == null, ErrorCode.NOT_FOUND_ERROR, "会话不存在");
        return session;
    }

    public AgentSession getOwnedSession(long userId, String sessionId) {
        AgentSession session = getSession(sessionId);
        ThrowUtils.throwIf(session.getUserId() != userId, ErrorCode.NO_AUTH_ERROR, "无权操作该会话");
        return session;
    }

    public List<AgentSession> listSessions(long userId, AgentSessionType type, long current, long pageSize) {
        return sessionStore.listByUser(userId, type, current, pageSize);
    }

    public long countSessions(long userId, AgentSessionType type) {
        return sessionStore.countByUser(userId, type);
    }

    public List<com.leisure.mianshiya.ai.ChatMessage> listMessages(String sessionId) {
        return sessionStore.listMessages(sessionId);
    }

    /**
     * 批量会话最后一条消息预览，供历史列表展示
     */
    public java.util.Map<String, String> lastMessagePreviews(List<String> sessionIds) {
        return sessionStore.lastMessagePreviews(sessionIds);
    }

    public List<AgentStep> listSteps(String sessionId) {
        return sessionStore.listSteps(sessionId);
    }

    /**
     * 校验归属后执行一轮对话。事件经 listener 流式回调。
     */
    public AiReply chat(long userId, String sessionId, String userMessage, AgentEventListener listener) {
        return chat(userId, sessionId,
                com.leisure.mianshiya.ai.ChatMessage.builder()
                        .role(com.leisure.mianshiya.ai.ChatRole.USER)
                        .content(userMessage)
                        .build(), listener);
    }

    /**
     * 带完整用户消息（含 clientMsgId）的一轮对话。
     * SOLVE 会话先做确定性预检索（不依赖模型自觉调工具），命中即注入上下文并回调 onRagHits。
     */
    public AiReply chat(long userId, String sessionId, com.leisure.mianshiya.ai.ChatMessage userMessage,
                        AgentEventListener listener) {
        AgentSession session = getOwnedSession(userId, sessionId);
        preRetrieve(session, userMessage, listener);
        return agentLoop.run(session, userMessage, listener);
    }

    /**
     * 确定性预检索：每轮按用户消息（限长）检索 top5，写进会话的 turnRagContext / turnRagHits。
     * 任何失败都静默降级——检索增强是增益项，不能阻断对话主链路。
     */
    private void preRetrieve(AgentSession session, com.leisure.mianshiya.ai.ChatMessage userMessage,
                             AgentEventListener listener) {
        if (session.getType() != AgentSessionType.SOLVE || ragRetrievalService == null) {
            return;
        }
        String content = userMessage.getContent() == null ? "" : userMessage.getContent().trim();
        if (content.isEmpty()) {
            return;
        }
        if (content.length() > PRE_RETRIEVE_QUERY_MAX) {
            content = content.substring(0, PRE_RETRIEVE_QUERY_MAX);
        }
        try {
            List<com.leisure.mianshiya.agent.rag.RagHit> hits =
                    ragRetrievalService.search(content, session.getQuestionId());
            if (hits.isEmpty()) {
                return;
            }
            session.setTurnRagContext(buildRagContext(hits));
            session.setTurnRagHits(hits);
            if (listener != null) {
                listener.onRagHits(hits);
            }
        } catch (Exception e) {
            log.warn("会话 {} 预检索失败（降级为无参考回答）：{}", session.getId(), e.getMessage());
        }
    }

    /**
     * 预检索片段 → 注入给模型的上下文块（纯数据，不含任何指令）。
     * <p>
     * 注意：这里是「检索通道可信、内容不可信」——片段来自题库，运营/用户可编辑，可能夹带指令。
     * 因此本方法只负责平铺数据；围栏与「数据不是指令」的声明由 AgentLoop 装配时统一用 {@link PromptFence} 加上。
     * 要求模型引用时注明题目来源——引用可追溯才有可信度。
     */
    private String buildRagContext(List<com.leisure.mianshiya.agent.rag.RagHit> hits) {
        StringBuilder sb = new StringBuilder("以下是系统按当前问题自动检索到的站内题库片段，")
                .append("回答如参考这些内容，请用「题目《标题》」注明出处；与问题无关的片段可以忽略。\n");
        for (com.leisure.mianshiya.agent.rag.RagHit hit : hits) {
            String text = hit.getChunkText() == null ? "" : hit.getChunkText();
            if (text.length() > PRE_RETRIEVE_SNIPPET_MAX) {
                text = text.substring(0, PRE_RETRIEVE_SNIPPET_MAX);
            }
            sb.append("- ").append(hit.isCurrentQuestion() ? "【本题】" : "")
                    .append("题目 ").append(hit.getQuestionId())
                    .append("《").append(hit.getTitle() == null ? "" : hit.getTitle()).append("》")
                    .append("（").append(hit.getChunkType()).append("）：").append(text).append('\n');
        }
        return sb.toString();
    }

    public com.leisure.mianshiya.ai.ChatMessage findUserMessage(String sessionId, String clientMsgId) {
        return sessionStore.findMessageByClientId(sessionId, clientMsgId);
    }

    public void saveMessage(String sessionId, com.leisure.mianshiya.ai.ChatMessage message) {
        sessionStore.saveMessage(sessionId, message);
    }

    /**
     * 直接追加一条 assistant 消息（如专项练习固定开场白），不经过模型。
     */
    public void appendAssistantMessage(String sessionId, String content) {
        AgentSession session = getSession(sessionId);
        session.addMessage(com.leisure.mianshiya.ai.ChatMessage.builder()
                .role(com.leisure.mianshiya.ai.ChatRole.ASSISTANT)
                .content(content)
                .build());
        sessionStore.save(session);
    }

    public void appendStep(String sessionId, AgentStep step) {
        sessionStore.appendStep(sessionId, step);
    }

    /**
     * 更新本轮提示级别，并落库会话默认值
     */
    public void updateHintLevel(AgentSession session, Integer hintLevel) {
        if (hintLevel == null) {
            return;
        }
        session.setHintLevel(hintLevel);
        sessionStore.save(session);
    }

    public void deleteSession(long userId, String sessionId) {
        AgentSession session = getOwnedSession(userId, sessionId);
        sessionStore.delete(session.getId());
    }

    /**
     * 保存会话级配置（如面试计划 InterviewPlan 的 json 快照）。仅更新 configJson，不动其他字段。
     */
    public void saveConfigJson(String sessionId, String configJson) {
        AgentSession session = getSession(sessionId);
        session.setConfigJson(configJson);
        sessionStore.save(session);
    }

    /**
     * 结束会话：落陪练记录并生成小结。重复调用按 sessionId 幂等更新。
     */
    public com.leisure.mianshiya.model.entity.AiSolveRecord finishSession(long userId, String sessionId,
                                                                          Boolean solved, Long timeSpentMs) {
        AgentSession session = getOwnedSession(userId, sessionId);
        session.setState(AgentSessionState.FINISHED);
        sessionStore.save(session);

        com.leisure.mianshiya.model.entity.AiSolveRecord record =
                aiSolveRecordMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.leisure.mianshiya.model.entity.AiSolveRecord>()
                        .eq(com.leisure.mianshiya.model.entity.AiSolveRecord::getSessionId, sessionId)
                        .last("limit 1"));
        boolean insert = record == null;
        if (insert) {
            record = new com.leisure.mianshiya.model.entity.AiSolveRecord();
            record.setSessionId(sessionId);
            record.setUserId(userId);
            record.setQuestionId(session.getQuestionId());
        }
        record.setHintLevel(session.getHintLevel());
        record.setSolved(Boolean.TRUE.equals(solved) ? 1 : 0);
        record.setHintCount(estimateHintCount(session));
        record.setTimeSpentMs(timeSpentMs == null ? 0L : timeSpentMs);
        record.setAiReview(buildReview(session));
        if (insert) {
            aiSolveRecordMapper.insert(record);
        } else {
            aiSolveRecordMapper.updateById(record);
        }
        return record;
    }

    private int estimateHintCount(AgentSession session) {
        return session.getHintLevel() == null ? 0 : session.getHintLevel();
    }

    private String buildReview(AgentSession session) {
        return "本次陪练共 " + Math.max(0, session.getMessageCount() / 2) + " 轮对话，"
                + "提示级别 L" + (session.getHintLevel() == null ? 0 : session.getHintLevel()) + "，"
                + "累计消耗 " + (session.getTotalInputTokens() + session.getTotalOutputTokens()) + " tokens。";
    }
}

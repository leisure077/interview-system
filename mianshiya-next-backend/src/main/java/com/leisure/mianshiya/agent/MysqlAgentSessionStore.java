package com.leisure.mianshiya.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatRole;
import com.leisure.mianshiya.ai.ToolCall;
import com.leisure.mianshiya.mapper.AiMessageMapper;
import com.leisure.mianshiya.mapper.AiSessionMapper;
import com.leisure.mianshiya.mapper.AiStepMapper;
import com.leisure.mianshiya.model.entity.AiMessage;
import com.leisure.mianshiya.model.entity.AiSession;
import com.leisure.mianshiya.model.entity.AiStep;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * MySQL 会话存储：会话行 + 消息流水 + 步骤流水。
 * <p>
 * 消息按 (sessionId, seq) 幂等写入，save 只追加比 {@code persistedMessageSeq} 更大的消息，
 * 长会话不会越存越慢；生成中的助手消息由 {@link #saveMessage} 单独刷新。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai.agent", name = "store", havingValue = "mysql", matchIfMissing = true)
public class MysqlAgentSessionStore implements AgentSessionStore {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Resource
    private AiSessionMapper aiSessionMapper;

    @Resource
    private AiMessageMapper aiMessageMapper;

    @Resource
    private AiStepMapper aiStepMapper;

    @Override
    public AgentSession create(AgentSession session) {
        if (session.getId() == null) {
            session.setId(UUID.randomUUID().toString().replace("-", ""));
        }
        if (session.getType() == null) {
            session.setType(AgentSessionType.CHAT);
        }
        if (session.getState() == null) {
            session.setState(AgentSessionState.CREATED);
        }
        if (session.getHintLevel() == null) {
            session.setHintLevel(0);
        }
        LocalDateTime now = LocalDateTime.now();
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        aiSessionMapper.insert(toRow(session));
        return session;
    }

    @Override
    public AgentSession get(String id) {
        AiSession row = aiSessionMapper.selectById(id);
        if (row == null) {
            return null;
        }
        AgentSession session = fromRow(row);
        session.replaceMessages(listMessages(id));
        return session;
    }

    @Override
    public void save(AgentSession session) {
        if (session == null || session.getId() == null) {
            return;
        }
        aiSessionMapper.updateById(toRow(session));
        int persisted = session.getPersistedMessageSeq();
        List<ChatMessage> pending = session.snapshotMessages().stream()
                .filter(m -> m.getSeq() != null && m.getSeq() > persisted)
                .collect(Collectors.toList());
        for (ChatMessage message : pending) {
            aiMessageMapper.upsert(toRow(session.getId(), message));
        }
        if (!pending.isEmpty()) {
            session.setPersistedMessageSeq(session.getMessageSeq());
        }
    }

    @Override
    public void delete(String id) {
        aiSessionMapper.deleteById(id);
    }

    @Override
    public List<AgentSession> listByUser(long userId, AgentSessionType type, long current, long pageSize) {
        LambdaQueryWrapper<AiSession> wrapper = new LambdaQueryWrapper<AiSession>()
                .eq(AiSession::getUserId, userId)
                .eq(type != null, AiSession::getType, type == null ? null : type.name())
                .orderByDesc(AiSession::getUpdateTime);
        Page<AiSession> page = aiSessionMapper.selectPage(new Page<>(current, pageSize), wrapper);
        return page.getRecords().stream().map(this::fromRow).collect(Collectors.toList());
    }

    @Override
    public long countByUser(long userId, AgentSessionType type) {
        LambdaQueryWrapper<AiSession> wrapper = new LambdaQueryWrapper<AiSession>()
                .eq(AiSession::getUserId, userId)
                .eq(type != null, AiSession::getType, type == null ? null : type.name());
        return aiSessionMapper.selectCount(wrapper);
    }

    @Override
    public List<ChatMessage> listMessages(String sessionId) {
        List<AiMessage> rows = aiMessageMapper.selectList(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getSessionId, sessionId)
                .orderByAsc(AiMessage::getSeq));
        List<ChatMessage> messages = new ArrayList<>(rows.size());
        for (AiMessage row : rows) {
            messages.add(fromRow(row));
        }
        return messages;
    }

    @Override
    public Map<String, String> lastMessagePreviews(List<String> sessionIds) {
        Map<String, String> previews = new HashMap<>();
        if (sessionIds == null || sessionIds.isEmpty()) {
            return previews;
        }
        List<AiMessage> rows = aiMessageMapper.selectLastDialogMessages(sessionIds);
        for (AiMessage row : rows) {
            String content = row.getContent();
            if (content == null || content.trim().isEmpty()) {
                continue;
            }
            String normalized = content.replaceAll("\\s+", " ").trim();
            previews.put(row.getSessionId(), normalized.length() > 80
                    ? normalized.substring(0, 80) + "…"
                    : normalized);
        }
        return previews;
    }

    @Override
    public List<AgentStep> listSteps(String sessionId) {
        List<AiStep> rows = aiStepMapper.selectList(new LambdaQueryWrapper<AiStep>()
                .eq(AiStep::getSessionId, sessionId)
                .orderByAsc(AiStep::getSeq));
        List<AgentStep> steps = new ArrayList<>(rows.size());
        for (AiStep row : rows) {
            steps.add(AgentStep.builder()
                    .kind(parseEnum(AgentStepKind.class, row.getKind()))
                    .toolName(row.getToolName())
                    .content(row.getContent())
                    .costMs(row.getCostMs() == null ? 0L : row.getCostMs())
                    .build());
        }
        return steps;
    }

    @Override
    public void saveMessage(String sessionId, ChatMessage message) {
        if (message == null || message.getSeq() == null) {
            return;
        }
        aiMessageMapper.upsert(toRow(sessionId, message));
    }

    @Override
    public ChatMessage findMessageByClientId(String sessionId, String clientMsgId) {
        if (clientMsgId == null || clientMsgId.isEmpty()) {
            return null;
        }
        AiMessage row = aiMessageMapper.selectOne(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getSessionId, sessionId)
                .eq(AiMessage::getClientMsgId, clientMsgId)
                .last("limit 1"));
        return row == null ? null : fromRow(row);
    }

    @Override
    public void appendStep(String sessionId, AgentStep step) {
        if (step == null) {
            return;
        }
        AiStep row = new AiStep();
        row.setSessionId(sessionId);
        row.setSeq(step.getSeq());
        row.setKind(step.getKind() == null ? null : step.getKind().name());
        row.setToolName(step.getToolName());
        row.setContent(step.getContent());
        row.setCostMs(step.getCostMs());
        aiStepMapper.upsert(row);
    }

    private AiSession toRow(AgentSession session) {
        AiSession row = new AiSession();
        row.setId(session.getId());
        row.setUserId(session.getUserId());
        row.setType(session.getType() == null ? null : session.getType().name());
        row.setQuestionId(session.getQuestionId());
        row.setState(session.getState() == null ? null : session.getState().name());
        row.setTitle(session.getTitle());
        row.setHintLevel(session.getHintLevel());
        row.setProvider(session.getProvider());
        row.setModelCode(session.getModelCode());
        row.setPromptVersion(session.getPromptVersion());
        row.setConfigJson(session.getConfigJson());
        row.setHistorySummary(toSummaryJson(session));
        row.setTotalInputTokens(session.getTotalInputTokens());
        row.setTotalOutputTokens(session.getTotalOutputTokens());
        row.setMessageCount(session.getMessageCount());
        row.setStepCount(session.getStepCount());
        row.setLastMessageAt(toDate(session.getLastMessageAt()));
        row.setLastError(session.getLastError());
        row.setCreateTime(toDate(session.getCreatedAt()));
        row.setUpdateTime(toDate(session.getUpdatedAt()));
        return row;
    }

    private AgentSession fromRow(AiSession row) {
        AgentSession session = new AgentSession();
        session.setId(row.getId());
        session.setUserId(row.getUserId() == null ? 0L : row.getUserId());
        session.setType(parseEnum(AgentSessionType.class, row.getType()));
        session.setState(parseEnum(AgentSessionState.class, row.getState()));
        session.setTitle(row.getTitle());
        session.setQuestionId(row.getQuestionId());
        session.setHintLevel(row.getHintLevel());
        session.setProvider(row.getProvider());
        session.setModelCode(row.getModelCode());
        session.setPromptVersion(row.getPromptVersion());
        session.setConfigJson(row.getConfigJson());
        applySummaryJson(session, row.getHistorySummary());
        session.setTotalInputTokens(row.getTotalInputTokens() == null ? 0 : row.getTotalInputTokens());
        session.setTotalOutputTokens(row.getTotalOutputTokens() == null ? 0 : row.getTotalOutputTokens());
        session.setMessageCount(row.getMessageCount() == null ? 0 : row.getMessageCount());
        session.setStepCount(row.getStepCount() == null ? 0 : row.getStepCount());
        session.setLastError(row.getLastError());
        session.setLastMessageAt(toLocalDateTime(row.getLastMessageAt()));
        session.setCreatedAt(toLocalDateTime(row.getCreateTime()));
        session.setUpdatedAt(toLocalDateTime(row.getUpdateTime()));
        return session;
    }

    private AiMessage toRow(String sessionId, ChatMessage message) {
        AiMessage row = new AiMessage();
        row.setSessionId(sessionId);
        row.setSeq(message.getSeq());
        row.setRole(message.getRole() == null ? null : message.getRole().name());
        row.setContent(message.getContent());
        row.setToolCalls(writeJson(message.getToolCalls()));
        row.setToolCallId(message.getToolCallId());
        row.setName(message.getName());
        row.setTokens(message.getTokens());
        row.setClientMsgId(message.getClientMsgId());
        row.setStatus(message.getStatus() == null ? "DONE" : message.getStatus());
        return row;
    }

    private ChatMessage fromRow(AiMessage row) {
        return ChatMessage.builder()
                .role(parseEnum(ChatRole.class, row.getRole()))
                .content(row.getContent())
                .toolCalls(readToolCalls(row.getToolCalls()))
                .toolCallId(row.getToolCallId())
                .name(row.getName())
                .tokens(row.getTokens())
                .seq(row.getSeq())
                .clientMsgId(row.getClientMsgId())
                .status(row.getStatus())
                .build();
    }

    private List<ToolCall> readToolCalls(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<ToolCall>>() {
            });
        } catch (Exception e) {
            log.warn("解析消息工具调用失败：{}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /** 早期历史摘要 ↔ json（{"upTo":n,"text":"..."}）；解析失败按无摘要处理，不影响会话加载 */
    private String toSummaryJson(AgentSession session) {
        if (session.getHistorySummary() == null || session.getHistorySummary().isEmpty()) {
            return null;
        }
        try {
            java.util.Map<String, Object> node = new java.util.LinkedHashMap<>();
            node.put("upTo", session.getSummaryUpTo());
            node.put("text", session.getHistorySummary());
            return MAPPER.writeValueAsString(node);
        } catch (Exception e) {
            log.warn("序列化会话摘要失败：{}", e.getMessage());
            return null;
        }
    }

    private void applySummaryJson(AgentSession session, String json) {
        if (json == null || json.isEmpty()) {
            return;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode node = MAPPER.readTree(json);
            session.setSummaryUpTo(node.path("upTo").asInt(0));
            session.setHistorySummary(node.path("text").asText(null));
        } catch (Exception e) {
            log.warn("解析会话摘要失败：{}", e.getMessage());
        }
    }

    private String writeJson(List<ToolCall> toolCalls) {
        if (toolCalls == null || toolCalls.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(toolCalls);
        } catch (Exception e) {
            log.warn("序列化工具调用失败：{}", e.getMessage());
            return null;
        }
    }

    private <E extends Enum<E>> E parseEnum(Class<E> type, String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Date toDate(LocalDateTime time) {
        return time == null ? null : Date.from(time.atZone(ZoneId.systemDefault()).toInstant());
    }

    private LocalDateTime toLocalDateTime(Date date) {
        return date == null ? null : LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
    }
}

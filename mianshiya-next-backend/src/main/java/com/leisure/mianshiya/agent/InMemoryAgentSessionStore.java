package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatRole;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 内存会话存储：仅用于单测 / 本地无 MySQL 时跑通链路，重启即丢。
 * <p>
 * 默认走 MySQL 实现（{@link MysqlAgentSessionStore}），把
 * {@code mianshiya.ai.agent.store} 设为 {@code memory} 才启用本实现。
 */
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai.agent", name = "store", havingValue = "memory")
public class InMemoryAgentSessionStore implements AgentSessionStore {

    private final ConcurrentHashMap<String, AgentSession> sessions = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, List<AgentStep>> steps = new ConcurrentHashMap<>();

    @Override
    public AgentSession create(AgentSession session) {
        if (session.getId() == null) {
            session.setId(UUID.randomUUID().toString().replace("-", ""));
        }
        session.setType(session.getType() == null ? AgentSessionType.CHAT : session.getType());
        session.setState(session.getState() == null ? AgentSessionState.CREATED : session.getState());
        LocalDateTime now = LocalDateTime.now();
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        sessions.put(session.getId(), session);
        return session;
    }

    @Override
    public AgentSession get(String id) {
        return sessions.get(id);
    }

    @Override
    public void save(AgentSession session) {
        if (session != null && session.getId() != null) {
            session.setPersistedMessageSeq(session.getMessageSeq());
            sessions.put(session.getId(), session);
        }
    }

    @Override
    public void delete(String id) {
        sessions.remove(id);
        steps.remove(id);
    }

    @Override
    public List<AgentSession> listByUser(long userId, AgentSessionType type, long current, long pageSize) {
        return sessions.values().stream()
                .filter(s -> s.getUserId() == userId)
                .filter(s -> type == null || s.getType() == type)
                .sorted(Comparator.comparing(AgentSession::getUpdatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .skip(Math.max(0, (current - 1) * pageSize))
                .limit(pageSize)
                .collect(Collectors.toList());
    }

    @Override
    public long countByUser(long userId, AgentSessionType type) {
        return sessions.values().stream()
                .filter(s -> s.getUserId() == userId)
                .filter(s -> type == null || s.getType() == type)
                .count();
    }

    @Override
    public List<ChatMessage> listMessages(String sessionId) {
        AgentSession session = sessions.get(sessionId);
        return session == null ? new ArrayList<>() : session.snapshotMessages();
    }

    @Override
    public java.util.Map<String, String> lastMessagePreviews(List<String> sessionIds) {
        java.util.Map<String, String> previews = new java.util.HashMap<>();
        if (sessionIds == null) {
            return previews;
        }
        for (String sessionId : sessionIds) {
            List<ChatMessage> messages = listMessages(sessionId);
            for (int i = messages.size() - 1; i >= 0; i--) {
                ChatMessage message = messages.get(i);
                if (message.getRole() == ChatRole.USER || message.getRole() == ChatRole.ASSISTANT) {
                    String content = message.getContent();
                    if (content != null && !content.trim().isEmpty()) {
                        String normalized = content.replaceAll("\\s+", " ").trim();
                        previews.put(sessionId, normalized.length() > 80
                                ? normalized.substring(0, 80) + "…"
                                : normalized);
                    }
                    break;
                }
            }
        }
        return previews;
    }

    @Override
    public List<AgentStep> listSteps(String sessionId) {
        return new ArrayList<>(steps.getOrDefault(sessionId, new ArrayList<>()));
    }

    @Override
    public void saveMessage(String sessionId, ChatMessage message) {
        AgentSession session = sessions.get(sessionId);
        if (session == null || message == null) {
            return;
        }
        List<ChatMessage> current = session.snapshotMessages();
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i).getSeq() != null && current.get(i).getSeq().equals(message.getSeq())) {
                current.set(i, message);
                session.replaceMessages(current);
                return;
            }
        }
        session.addMessage(message);
    }

    @Override
    public ChatMessage findMessageByClientId(String sessionId, String clientMsgId) {
        if (clientMsgId == null) {
            return null;
        }
        return listMessages(sessionId).stream()
                .filter(m -> clientMsgId.equals(m.getClientMsgId()))
                .findFirst()
                .orElse(null);
    }

    @Override
    public synchronized void appendStep(String sessionId, AgentStep step) {
        if (step == null) {
            return;
        }
        List<AgentStep> list = steps.computeIfAbsent(sessionId, k -> new ArrayList<>());
        list.add(step);
    }
}

package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatRole;

import java.util.ArrayList;
import java.util.List;

/**
 * 上下文守卫：防止长会话把 token 预算打爆。
 * <p>
 * 规则（按优先级）：
 * <ol>
 *   <li>system 提示永远保留；</li>
 *   <li>单条工具结果截断到 800 字（工具返回的检索片段/题目正文最容易失控）；</li>
 *   <li>只保留最近 N 轮对话；</li>
 *   <li>总量仍超预算时，从最旧的非 system 消息开始丢。</li>
 * </ol>
 */
public final class ContextGuard {

    public static final int TOOL_CONTENT_LIMIT = 800;

    private ContextGuard() {
    }

    public static List<ChatMessage> trim(List<ChatMessage> messages, int maxTokens, int maxHistoryTurns) {
        if (messages == null || messages.isEmpty()) {
            return new ArrayList<>();
        }
        List<ChatMessage> normalized = new ArrayList<>(messages.size());
        for (ChatMessage message : messages) {
            normalized.add(truncate(message));
        }

        int keep = Math.max(2, maxHistoryTurns * 2);
        List<ChatMessage> trimmed = new ArrayList<>();
        int systemEnd = 0;
        while (systemEnd < normalized.size() && normalized.get(systemEnd).getRole() == ChatRole.SYSTEM) {
            trimmed.add(normalized.get(systemEnd));
            systemEnd++;
        }
        List<ChatMessage> history = normalized.subList(systemEnd, normalized.size());
        int from = Math.max(0, history.size() - keep);
        trimmed.addAll(history.subList(from, history.size()));

        // 预算兜底：从最旧的对话消息开始丢，system 除外
        while (trimmed.size() > systemEnd && estimateTokens(trimmed) > maxTokens) {
            trimmed.remove(systemEnd);
        }
        // 每条工具结果再兜一层硬上限（防止单条 100k 的工具输出）
        return trimmed;
    }

    public static int estimateTokens(List<ChatMessage> messages) {
        int total = 0;
        for (ChatMessage message : messages) {
            total += estimateTokens(message.getContent());
        }
        return total;
    }

    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        // 中文按 1 token/字，ASCII 按 4 字符/token 粗估，宁可高估也不超预算
        int cjk = countCjk(text);
        return cjk + (text.length() - cjk) / 4 + 1;
    }

    private static int countCjk(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 127) {
                count++;
            }
        }
        return count;
    }

    private static ChatMessage truncate(ChatMessage message) {
        if (message == null) {
            return null;
        }
        String content = message.getContent();
        if (content == null || content.length() <= TOOL_CONTENT_LIMIT) {
            return message;
        }
        String cut = content.substring(0, TOOL_CONTENT_LIMIT) + "…（已截断）";
        return ChatMessage.builder()
                .role(message.getRole())
                .content(cut)
                .toolCalls(message.getToolCalls())
                .toolCallId(message.getToolCallId())
                .name(message.getName())
                .tokens(message.getTokens())
                .seq(message.getSeq())
                .clientMsgId(message.getClientMsgId())
                .status(message.getStatus())
                .build();
    }
}

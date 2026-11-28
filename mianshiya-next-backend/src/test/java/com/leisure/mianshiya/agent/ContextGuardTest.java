package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 上下文守卫：长会话不能把 system 提示挤掉，也不能让单条工具输出把预算打爆。
 */
class ContextGuardTest {

    private static ChatMessage msg(ChatRole role, String content) {
        return ChatMessage.builder().role(role).content(content).build();
    }

    @Test
    void emptyOrNullShouldReturnEmptyList() {
        assertTrue(ContextGuard.trim(null, 6000, 6).isEmpty());
        assertTrue(ContextGuard.trim(Collections.emptyList(), 6000, 6).isEmpty());
    }

    @Test
    void shouldKeepSystemPromptAndOnlyRecentTurns() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(msg(ChatRole.SYSTEM, "你是面试官"));
        for (int i = 0; i < 10; i++) {
            messages.add(msg(ChatRole.USER, "问题" + i));
            messages.add(msg(ChatRole.ASSISTANT, "回答" + i));
        }

        List<ChatMessage> trimmed = ContextGuard.trim(messages, 100_000, 2);

        // system + 最近 2 轮（4 条）
        assertEquals(5, trimmed.size());
        assertEquals(ChatRole.SYSTEM, trimmed.get(0).getRole());
        assertEquals("问题8", trimmed.get(1).getContent());
        assertEquals("回答9", trimmed.get(4).getContent());
    }

    @Test
    void longToolContentShouldBeTruncated() {
        String huge = repeat('a', 5000);
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(msg(ChatRole.SYSTEM, "system"));
        messages.add(msg(ChatRole.TOOL, huge));

        List<ChatMessage> trimmed = ContextGuard.trim(messages, 100_000, 6);

        String toolContent = trimmed.get(trimmed.size() - 1).getContent();
        assertTrue(toolContent.length() < huge.length());
        assertTrue(toolContent.startsWith(repeat('a', ContextGuard.TOOL_CONTENT_LIMIT)));
        assertTrue(toolContent.endsWith("（已截断）"));
    }

    @Test
    void shouldDropOldestMessagesWhenOverTokenBudget() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(msg(ChatRole.SYSTEM, "系统提示"));
        for (int i = 0; i < 20; i++) {
            messages.add(msg(ChatRole.USER, "第" + i + "轮问题"));
            messages.add(msg(ChatRole.ASSISTANT, "第" + i + "轮回答"));
        }

        List<ChatMessage> trimmed = ContextGuard.trim(messages, 20, 100);

        assertEquals(ChatRole.SYSTEM, trimmed.get(0).getRole(), "system 提示不允许被丢弃");
        assertTrue(trimmed.size() < messages.size(), "超出预算必须丢弃历史消息");
        assertEquals("第19轮回答", trimmed.get(trimmed.size() - 1).getContent(), "保留最新的消息");
        assertTrue(ContextGuard.estimateTokens(trimmed) <= 20, "裁剪后应落在预算内");
    }

    @Test
    void estimateTokensShouldCountCjkPerCharAndAsciiByFour() {
        assertEquals(0, ContextGuard.estimateTokens((String) null));
        assertEquals(0, ContextGuard.estimateTokens(""));
        assertEquals(3, ContextGuard.estimateTokens("你好"));
        assertEquals(2, ContextGuard.estimateTokens("abcd"));
        assertEquals(2, ContextGuard.estimateTokens("a中"));
    }

    private static String repeat(char c, int times) {
        StringBuilder sb = new StringBuilder(times);
        for (int i = 0; i < times; i++) {
            sb.append(c);
        }
        return sb.toString();
    }
}

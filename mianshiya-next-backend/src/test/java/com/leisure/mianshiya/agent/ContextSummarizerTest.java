package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.AiPrompt;
import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatRole;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 长会话压缩：超过阈值触发摘要并裁掉已覆盖历史；未触发不调模型；摘要失败退回纯滑窗。
 */
class ContextSummarizerTest {

    private static final int SUMMARIZE_AFTER_TURNS = 4;

    private static final int KEEP_TURNS = 2;

    private static void fillTurns(AgentSession session, int turns) {
        for (int i = 1; i <= turns; i++) {
            session.addMessage(ChatMessage.builder().role(ChatRole.USER).content("u" + i).build());
            session.addMessage(ChatMessage.builder().role(ChatRole.ASSISTANT).content("a" + i).build());
        }
    }

    private static AgentSession runWith(ScriptedAiProvider provider, int prefillTurns, String userMessage) {
        InMemoryAgentSessionStore store = new InMemoryAgentSessionStore();
        AgentLoop loop = new AgentLoop(provider, new ToolRegistry(Collections.emptyList()), store);
        AiPropertiesHolder properties = new AiPropertiesHolder();
        ReflectionTestUtils.setField(loop, "contextSummarizer",
                new ContextSummarizer(provider, properties.agentProps()));
        ReflectionTestUtils.setField(loop, "aiProperties", properties.agentProps());
        AgentSession session = store.create(1L, AgentSessionType.CHAT, "长会话");
        fillTurns(session, prefillTurns);
        loop.run(session, userMessage, new AgentEventListener() {
        });
        return session;
    }

    /** 构造带阈值参数的 AiProperties（只设 agent 相关项） */
    private static class AiPropertiesHolder {
        com.leisure.mianshiya.ai.AiProperties agentProps() {
            com.leisure.mianshiya.ai.AiProperties p = new com.leisure.mianshiya.ai.AiProperties();
            p.getAgent().setSummarizeAfterTurns(SUMMARIZE_AFTER_TURNS);
            p.getAgent().setSummaryKeepTurns(KEEP_TURNS);
            p.getAgent().setSummaryMaxChars(200);
            return p;
        }
    }

    @Test
    void shouldSummarizeWhenThresholdExceeded() {
        ScriptedAiProvider provider = new ScriptedAiProvider();
        provider.addReply(new AiReply("摘要：用户前 3 轮在问 Redis 持久化。", 100, 20));
        provider.addReply(new AiReply("最终答复", 3, 2, null));

        AgentSession session = runWith(provider, 5, "第6问");

        assertEquals(2, provider.callCount(), "一次摘要调用 + 一次正式回答");
        // 预填 5 轮(10 条) + 新消息 1 条 = 11；保留 KEEP_TURNS*2=4 条 → 切点 7 对齐到 USER → 8
        assertEquals(8, session.getSummaryUpTo(), "摘要应覆盖前 4 轮（8 条）");
        assertTrue(session.getHistorySummary().contains("Redis"));
        assertTrue(session.getTotalInputTokens() >= 100, "摘要消耗应计入会话 token");

        List<ChatMessage> summaryCall = provider.seenContexts().get(0);
        String summaryPrompt = summaryCall.get(0).getContent();
        assertTrue(summaryPrompt.contains("用户：u1") && summaryPrompt.contains("用户：u4"), "待摘要对话应覆盖被裁掉的轮次");
        assertTrue(summaryPrompt.contains("新增对话"));

        List<ChatMessage> mainCall = provider.seenContexts().get(1);
        String system = mainCall.get(0).getContent();
        assertTrue(system.contains("【早期对话摘要】"));
        assertTrue(system.contains("<untrusted kind=\"早期对话摘要\""), "摘要源自用户发言，进 System 位必须围栏");
        long history = mainCall.stream().filter(m -> m.getRole() != ChatRole.SYSTEM).count();
        assertEquals(3, history, "上下文只带保留窗口（对齐后 U5/A5）+ 新消息，已摘要部分不再重复送入");
        assertEquals("u5", mainCall.get(1).getContent(), "保留窗口应从第 5 轮开始");
    }

    @Test
    void shouldNotCallModelBelowThreshold() {
        ScriptedAiProvider provider = new ScriptedAiProvider();
        provider.addReply(new AiReply("最终答复", 3, 2, null));

        AgentSession session = runWith(provider, 3, "第4问");

        assertEquals(1, provider.callCount(), "未超阈值不应有摘要调用");
        assertEquals(0, session.getSummaryUpTo());
        assertNull(session.getHistorySummary());
    }

    @Test
    void summaryFailureShouldFallbackToSlidingWindow() {
        ScriptedAiProvider provider = new ScriptedAiProvider() {
            @Override
            public AiReply complete(AiPrompt prompt) {
                throw new IllegalStateException("summary endpoint down");
            }
        };
        provider.addReply(new AiReply("最终答复", 3, 2, null));

        AgentSession session = runWith(provider, 6, "第7问");

        assertEquals(0, session.getSummaryUpTo(), "失败不应推进摘要游标");
        assertNull(session.getHistorySummary());
        assertEquals(1, provider.callCount(), "摘要调用抛异常未记录上下文；正式回答仍应完成");
        List<ChatMessage> mainCall = provider.seenContexts().get(0);
        assertTrue(mainCall.size() <= 1 + 12 + 1, "退化为 ContextGuard 滑窗（系统位 + ≤12 条 + 新消息）");
    }

    @Test
    void alignToUserStartShouldKeepToolPairs() {
        List<ChatMessage> msgs = Arrays.asList(
                ChatMessage.builder().role(ChatRole.USER).content("u1").build(),
                ChatMessage.builder().role(ChatRole.ASSISTANT).content("a1").build(),
                ChatMessage.builder().role(ChatRole.USER).content("u2").build(),
                ChatMessage.builder().role(ChatRole.TOOL).content("t").build(),
                ChatMessage.builder().role(ChatRole.USER).content("u3").build(),
                ChatMessage.builder().role(ChatRole.ASSISTANT).content("a3").build());
        assertEquals(2, ContextSummarizer.alignToUserStart(msgs, 2), "切点已是 USER 则原样");
        assertEquals(4, ContextSummarizer.alignToUserStart(msgs, 3), "切点落在 TOOL 上要向前对齐到下一条 USER");
        assertEquals(0, ContextSummarizer.alignToUserStart(msgs, 5), "之后没有 USER 则不压缩");
    }
}

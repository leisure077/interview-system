package com.leisure.mianshiya.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * mock provider 必须是稳定的、并且看得出自己是 mock。
 * <p>
 * 稳定性让「第二次读命中缓存/命中数据库」这类回归可比；
 * 自我标注让它的内容不会被误当成模型质量写进简历或文档。
 */
class MockAiProviderTest {

    private final MockAiProvider provider = new MockAiProvider();

    @Test
    void shouldBeDeterministicForTheSamePrompt() {
        AiPrompt prompt = new AiPrompt("角色约束", "题目：如何保证缓存与数据库一致\n参考题解：先更新库再删缓存");
        AiReply first = provider.complete(prompt);
        AiReply second = provider.complete(prompt);

        assertEquals(first.getContent(), second.getContent(), "同一提示词两次生成不一致，回归数据没有意义");
        assertEquals(first.getInputTokens(), second.getInputTokens());
        assertEquals(first.getOutputTokens(), second.getOutputTokens());
    }

    @Test
    void shouldMarkItselfAsPlaceholderContent() {
        AiPrompt prompt = new AiPrompt("角色约束", "题目：ThreadLocal 会泄漏吗\n参考题解：（无）");
        String content = provider.complete(prompt).getContent();

        assertTrue(content.contains("mock"), "正文没有标明自己是占位内容，容易被当成模型输出");
        assertTrue(content.contains("ThreadLocal 会泄漏吗"), "标题没被带进正文，看不出是针对哪道题生成的");
    }

    @Test
    void shouldEstimateNonZeroTokens() {
        AiPrompt prompt = new AiPrompt("abcdefgh", "题目：如何保证缓存与数据库一致\n参考题解：先更新库再删缓存");
        AiReply reply = provider.complete(prompt);

        // 成本记账走的是这两个数，为 0 的话接口和报表都看不出问题，直到真接模型才发现记错了
        assertTrue(reply.getInputTokens() > 0);
        assertTrue(reply.getOutputTokens() > 0);
        assertEquals("mock", provider.providerName());
        assertEquals("local-template", provider.modelCode());
    }
}

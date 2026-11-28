package com.leisure.mianshiya.ai;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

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

    @Test
    void shouldStreamTheSameTextItWouldReturnWhole() {
        AiPrompt prompt = new AiPrompt("角色约束", "题目：如何设计一个秒杀系统\n参考题解：（无）");
        List<String> chunks = new ArrayList<>();
        AiReply streamed = provider.stream(prompt, chunks::add);

        // 流式给出去的内容必须和落库的整段逐字相同，否则缓存里存的是 A、用户看到的是 B
        assertEquals(streamed.getContent(), String.join("", chunks));
        assertTrue(chunks.size() > 1, "一次给完整段等于没有流式，前端渲染逻辑测不到");
    }

    @Test
    void shouldFallBackToOneShotWhenProviderDoesNotStream() {
        AiPrompt prompt = new AiPrompt("角色约束", "题目：只支持整段返回的 provider");
        List<String> chunks = new ArrayList<>();
        // 只实现 complete 的实现类要能直接用默认 stream，退化成整段给出而不是报错
        AiProvider oneShotOnly = new OneShotProvider();
        AiReply reply = oneShotOnly.stream(prompt, chunks::add);

        assertEquals(1, chunks.size());
        assertEquals(reply.getContent(), chunks.get(0));
    }

    @Test
    void shouldCallRetrieveKnowledgeWithQueryArgument() {
        List<ToolDef> tools = new ArrayList<>();
        tools.add(new ToolDef("retrieve_knowledge", "检索知识",
                "{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\"}}}"));
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.builder().role(ChatRole.USER).content("Redis 持久化有哪些方式").build());

        AiReply reply = provider.chat(messages, tools, ChatOptions.builder().build());

        assertEquals(1, reply.getToolCalls().size());
        ToolCall call = reply.getToolCalls().get(0);
        assertEquals("retrieve_knowledge", call.getName());
        assertTrue(call.getArguments().contains("\"query\""), "参数名必须匹配工具 schema 的 query");
        assertFalse(call.getArguments().contains("\"text\""), "传 text 会让检索工具直接失败");
    }

    /**
     * 模拟一个没有流式能力的 provider：只实现 complete
     */
    private static final class OneShotProvider implements AiProvider {

        @Override
        public String providerName() {
            return "one-shot";
        }

        @Override
        public String modelCode() {
            return "test";
        }

        @Override
        public AiReply complete(AiPrompt prompt) {
            return new AiReply("整段返回，没有增量", 3, 5);
        }
    }
}

package com.leisure.mianshiya.ai;

import com.leisure.mianshiya.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Gemini provider 的可离线部分：请求装配、响应解析、重试判定、缺 key 的启动失败。
 * <p>
 * 网络行为（退避、代理）不在这里测 —— 那部分靠 perf/ai/ai_quality_eval.py 的小样本实弹验证。
 */
class GeminiAiProviderTest {

    private AiProperties propsWithKey() {
        AiProperties properties = new AiProperties();
        properties.getGemini().setApiKey("test-key-not-real");
        return properties;
    }

    @Test
    void missingApiKeyShouldFailFastAtAssembly() {
        AiProperties empty = new AiProperties();
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new GeminiAiProvider(empty));
        assertTrue(e.getMessage().contains("GEMINI_API_KEY"), "报错要直接告诉缺哪个环境变量");
    }

    @Test
    void requestBodyShouldCarryModelAndBothPromptRoles() {
        GeminiAiProvider provider = new GeminiAiProvider(propsWithKey());
        AiPrompt prompt = new AiPrompt("角色约束", "题目：Redis 过期策略\n参考题解：…");
        String body = provider.buildRequestBody(prompt);

        assertTrue(body.contains("\"model\":\"" + provider.modelCode() + "\""));
        assertTrue(body.contains("\"role\":\"system\""));
        assertTrue(body.contains("Redis 过期策略"), "中文提示词要原样进请求体");
    }

    @Test
    void allModelRequestsShouldEnableStreaming() {
        GeminiAiProvider provider = new GeminiAiProvider(propsWithKey());
        String promptBody = provider.buildRequestBody(new AiPrompt("system", "user"), true);
        String chatBody = provider.buildChatRequestBody(List.of(), List.of(),
                ChatOptions.builder().build(), true);

        assertTrue(promptBody.contains("\"stream\":true"), "单轮讲解也必须打开流式输出");
        assertTrue(chatBody.contains("\"stream\":true"), "Agent 对话必须打开流式输出");
        assertTrue(chatBody.contains("\"include_usage\":true"), "流式结束要回传 usage，token 记账不能丢");
    }

    @Test
    void streamParserShouldAggregateContentAndToolCallDeltas() throws Exception {
        String sse = "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"你好\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"，世界\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\","
                + "\"function\":{\"name\":\"retrieve_knowledge\",\"arguments\":\"{\\\"query\\\":\"}}]}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,"
                + "\"function\":{\"arguments\":\"\\\"Redis\\\"}\"}}]}}]}\n\n"
                + "data: {\"choices\":[{\"finish_reason\":\"tool_calls\"}],"
                + "\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":34}}\n\n"
                + "data: [DONE]\n\n";
        List<String> chunks = new ArrayList<>();

        AiReply reply = GeminiAiProvider.readStream(
                new ByteArrayInputStream(sse.getBytes(StandardCharsets.UTF_8)), chunks::add);

        assertEquals("你好，世界", reply.getContent());
        assertEquals(List.of("你好", "，世界"), chunks, "正文增量要按模型吐字顺序回调");
        assertEquals(12, reply.getInputTokens());
        assertEquals(34, reply.getOutputTokens());
        assertEquals(1, reply.getToolCalls().size());
        assertEquals("retrieve_knowledge", reply.getToolCalls().get(0).getName());
        assertEquals("{\"query\":\"Redis\"}", reply.getToolCalls().get(0).getArguments(),
                "分片的 arguments 要按 index 拼成完整 JSON");
    }

    @Test
    void parseShouldReturnContentWithRealUsageTokens() {
        String json = "{\"choices\":[{\"message\":{\"content\":\"## 一句话结论\\n正文\"},"
                + "\"finish_reason\":\"stop\"}],"
                + "\"usage\":{\"prompt_tokens\":211,\"completion_tokens\":340}}";
        AiReply reply = GeminiAiProvider.parseResponse(json);
        assertEquals("## 一句话结论\n正文", reply.getContent());
        // mock 里 token 是估的，这里必须是响应给的用量 —— 记账口径的切换点
        assertEquals(211, reply.getInputTokens());
        assertEquals(340, reply.getOutputTokens());
    }

    @Test
    void parseShouldTreatMissingUsageAsZeroNotCrash() {
        String json = "{\"choices\":[{\"message\":{\"content\":\"有正文\"}}]}";
        AiReply reply = GeminiAiProvider.parseResponse(json);
        assertEquals(0, reply.getInputTokens());
    }

    @Test
    void parseShouldRejectEmptyOrBrokenPayloads() {
        // 安全过滤 / 空返回：必须抛出让上层熔断，不能落一条空讲解
        BusinessException empty = assertThrows(BusinessException.class, () -> GeminiAiProvider.parseResponse(
                "{\"choices\":[{\"message\":{\"content\":\"\"},\"finish_reason\":\"SAFETY\"}]}"));
        assertTrue(empty.getMessage().contains("finish_reason"));
        assertThrows(BusinessException.class, () -> GeminiAiProvider.parseResponse("not-json"));
        assertThrows(BusinessException.class, () -> GeminiAiProvider.parseResponse("{}"));
    }

    @Test
    void retryTableShouldMatchGoogleSemantics() {
        assertTrue(GeminiAiProvider.isRetryable(503), "503 是容量信号，该退避重试");
        assertTrue(GeminiAiProvider.isRetryable(429));
        assertFalse(GeminiAiProvider.isRetryable(400), "请求本身错了，重试只是浪费预算");
        assertFalse(GeminiAiProvider.isRetryable(401), "key 不对，重试不会变对");
    }
}

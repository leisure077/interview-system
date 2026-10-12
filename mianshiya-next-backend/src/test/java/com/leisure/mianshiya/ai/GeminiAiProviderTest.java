package com.leisure.mianshiya.ai;

import com.leisure.mianshiya.exception.BusinessException;
import org.junit.jupiter.api.Test;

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

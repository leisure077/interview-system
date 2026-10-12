package com.leisure.mianshiya.ai;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Gemini provider：走 Google 的 OpenAI 兼容端点（chat/completions），和评测脚本
 * perf/ai/ai_quality_eval.py 的 real 模式同一份请求形态 —— 评的就是线上跑的这条通路。
 * <p>
 * 约定：
 * <ul>
 *   <li>key 只从环境变量注入（GEMINI_API_KEY），不写默认值、不进日志；没给 key 直接启动失败，
 *       而不是等第一个用户请求才炸。</li>
 *   <li>本机直连 Google 不通，代理按配置给（AI_PROXY_HOST/AI_PROXY_PORT）；留空 = 直连，
 *       部署到能出去的环境时少一个环境变量。</li>
 *   <li>429/5xx/IO 异常按退避重试；重试耗尽抛 BusinessException，
 *       由 controller 的 Tracer 计入异常熔断、降级到题库自带题解。</li>
 *   <li>token 记的是响应 usage 里的真实值，不再像 mock 那样按字符估算。</li>
 * </ul>
 * 流式沿用 {@link AiProvider#stream} 的默认实现：整段取回后由 AiStreamChunker 本地切块，
 * 上游真增量（streamGenerateContent）留给下一迭代。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai", name = "provider", havingValue = "gemini")
public class GeminiAiProvider implements AiProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AiProperties.Gemini config;
    private final HttpClient httpClient;

    public GeminiAiProvider(AiProperties aiProperties) {
        this.config = aiProperties.getGemini();
        if (StrUtil.isBlank(config.getApiKey())) {
            throw new IllegalStateException(
                    "mianshiya.ai.provider=gemini 但 GEMINI_API_KEY 为空：key 只走环境变量，不落仓库");
        }
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10));
        if (StrUtil.isNotBlank(config.getProxyHost()) && config.getProxyPort() > 0) {
            builder.proxy(ProxySelector.of(new InetSocketAddress(config.getProxyHost(), config.getProxyPort())));
        }
        this.httpClient = builder.build();
        log.info("Gemini provider 装配完成：model={}, proxy={}, 单次超时 {}s, 最多 {} 次尝试",
                config.getModel(),
                StrUtil.isBlank(config.getProxyHost()) ? "直连" : config.getProxyHost() + ":" + config.getProxyPort(),
                config.getTimeoutSeconds(), config.getMaxAttempts());
    }

    @Override
    public String providerName() {
        return "gemini";
    }

    @Override
    public String modelCode() {
        return config.getModel();
    }

    @Override
    public AiReply complete(AiPrompt prompt) {
        String body = buildRequestBody(prompt);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.getBaseUrl()))
                .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + config.getApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        BusinessException lastError = null;
        IOException lastIoError = null;
        for (int attempt = 1; attempt <= config.getMaxAttempts(); attempt++) {
            try {
                HttpResponse<String> response = httpClient.send(request,
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() == 200) {
                    return parseResponse(response.body());
                }
                if (!isRetryable(response.statusCode()) || attempt == config.getMaxAttempts()) {
                    // 错误体截断后再记：里面不会有 key，但没有理由把上游原文整段抄进日志
                    throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型调用失败 HTTP "
                            + response.statusCode() + " " + StrUtil.maxLength(response.body(), 200));
                }
                log.warn("模型调用返回 {}（容量信号），第 {} 次尝试，{}s 后重试",
                        response.statusCode(), attempt, config.getRetryBackoffSeconds() * attempt);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型调用被中断");
            } catch (IOException e) {
                if (attempt == config.getMaxAttempts()) {
                    throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型调用网络异常：" + e.getMessage());
                }
                lastIoError = e;
                log.warn("模型调用 IO 异常（{}），第 {} 次尝试，{}s 后重试",
                        e.getMessage(), attempt, config.getRetryBackoffSeconds() * attempt);
            }
            sleepBackoff(attempt);
        }
        // 循环里要么 return 要么 throw，走到这里说明重试预算被 IO 异常耗尽
        throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                "模型调用重试耗尽" + (lastIoError == null ? "" : "：" + lastIoError.getMessage()));
    }

    String buildRequestBody(AiPrompt prompt) {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", config.getModel());
        body.put("max_tokens", config.getMaxTokens());
        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", prompt.getSystem());
        messages.addObject().put("role", "user").put("content", prompt.getUser());
        return body.toString();
    }

    /**
     * 503 在 Google 这里是容量信号（high demand）不是故障，429 是配额，都值得退避再来一次；
     * 400/401 是请求本身或 key 的问题，重试只会浪费预算。
     */
    static boolean isRetryable(int statusCode) {
        return statusCode == 429 || statusCode == 500 || statusCode == 502 || statusCode == 503;
    }

    static AiReply parseResponse(String json) {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型响应不是合法 JSON");
        }
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        if (content.isMissingNode() || content.isNull() || StrUtil.isBlank(content.asText())) {
            // 安全过滤/空返回都会落到这里：给上层一个能熔断的异常，而不是落一条空讲解
            String finishReason = root.path("choices").path(0).path("finish_reason").asText("unknown");
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型没有产出正文，finish_reason=" + finishReason);
        }
        JsonNode usage = root.path("usage");
        return new AiReply(content.asText(),
                usage.path("prompt_tokens").asInt(0),
                usage.path("completion_tokens").asInt(0));
    }

    private void sleepBackoff(int attempt) {
        try {
            Thread.sleep(Duration.ofSeconds(config.getRetryBackoffSeconds() * attempt).toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型调用重试等待被中断");
        }
    }
}

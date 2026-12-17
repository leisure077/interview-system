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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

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
 * 所有请求都走 {@code stream=true}：正文增量直接回传前端，工具调用的参数按 delta 累积后
 * 再交给 Harness 执行。这样用户看到的是模型真实吐字节奏，而不是后端本地切块的假流式。
 * <p>
 * {@link #chat} 支持多轮上下文与工具调用：把消息历史和 tools 声明一起发给上游，
 * 解析返回里的 {@code tool_calls}，交给 Harness 去执行并把结果喂回。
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
        return stream(prompt, chunk -> {
        });
    }

    @Override
    public AiReply stream(AiPrompt prompt, Consumer<String> onChunk) {
        return streamWithRetry(buildRequestBody(prompt, true), onChunk);
    }

    @Override
    public AiReply chat(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions options) {
        return chatStream(messages, tools, options, chunk -> {
        });
    }

    @Override
    public AiReply chatStream(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions options,
                              Consumer<String> onChunk) {
        return streamWithRetry(buildChatRequestBody(messages, tools, options, true), onChunk);
    }

    /**
     * 流式 HTTP 调用 + 退避重试。
     * <p>
     * 已经开始向前端吐字后不再重试：重试会把同一段正文再发一遍，用户看到重复内容。
     * 只在「首个增量前」失败时才退避重来。
     */
    private AiReply streamWithRetry(String body, Consumer<String> onChunk) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.getBaseUrl()))
                .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + config.getApiKey())
                .header(com.leisure.mianshiya.config.TraceContext.HEADER, com.leisure.mianshiya.config.TraceContext.current())
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        IOException lastIoError = null;
        for (int attempt = 1; attempt <= config.getMaxAttempts(); attempt++) {
            boolean[] emitted = {false};
            try {
                HttpResponse<InputStream> response = httpClient.send(request,
                        HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() == 200) {
                    try (InputStream input = response.body()) {
                        return readStream(input, delta -> {
                            emitted[0] = true;
                            onChunk.accept(delta);
                        });
                    }
                }
                String errorBody;
                try (InputStream input = response.body()) {
                    errorBody = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                }
                if (!isRetryable(response.statusCode()) || attempt == config.getMaxAttempts()) {
                    throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型调用失败 HTTP "
                            + response.statusCode() + " " + StrUtil.maxLength(errorBody, 200));
                }
                log.warn("模型流式调用返回 {}（容量信号），第 {} 次尝试，{}s 后重试",
                        response.statusCode(), attempt, config.getRetryBackoffSeconds() * attempt);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型调用被中断");
            } catch (IOException e) {
                if (emitted[0]) {
                    throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                            "模型流式输出中断，已收到部分正文：" + e.getMessage());
                }
                if (attempt == config.getMaxAttempts()) {
                    throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型调用网络异常：" + e.getMessage());
                }
                lastIoError = e;
                log.warn("模型流式调用 IO 异常（{}），第 {} 次尝试，{}s 后重试",
                        e.getMessage(), attempt, config.getRetryBackoffSeconds() * attempt);
            }
            sleepBackoff(attempt);
        }
        throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                "模型调用重试耗尽" + (lastIoError == null ? "" : "：" + lastIoError.getMessage()));
    }

    /**
     * 解析 OpenAI 兼容的 SSE 数据流：正文增量逐个回调，工具调用参数按 index 累积。
     * 流结束时返回聚合后的完整结果，供落库、记账和 Harness 继续执行工具。
     */
    static AiReply readStream(InputStream input, Consumer<String> onChunk) throws IOException {
        StringBuilder content = new StringBuilder();
        Map<Integer, ToolCallBuilder> toolBuilders = new TreeMap<>();
        int[] usage = {0, 0};
        String finishReason = "unknown";
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith(":")) {
                    continue;
                }
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if (data.isEmpty()) {
                    continue;
                }
                if ("[DONE]".equals(data)) {
                    break;
                }
                JsonNode root;
                try {
                    root = MAPPER.readTree(data);
                } catch (JsonProcessingException e) {
                    log.warn("忽略无法解析的流式分片：{}", StrUtil.maxLength(data, 120));
                    continue;
                }
                JsonNode usageNode = root.path("usage");
                if (usageNode.isObject()) {
                    usage[0] = usageNode.path("prompt_tokens").asInt(usage[0]);
                    usage[1] = usageNode.path("completion_tokens").asInt(usage[1]);
                }
                JsonNode choice = root.path("choices").path(0);
                if (choice.isMissingNode() || choice.isNull()) {
                    continue;
                }
                finishReason = choice.path("finish_reason").asText(finishReason);
                JsonNode delta = choice.path("delta");
                String piece = delta.path("content").asText("");
                if (!piece.isEmpty()) {
                    content.append(piece);
                    onChunk.accept(piece);
                }
                JsonNode toolCalls = delta.path("tool_calls");
                if (toolCalls.isArray()) {
                    accumulateToolCalls(toolCalls, toolBuilders);
                }
            }
        }
        List<ToolCall> toolCalls = buildToolCalls(toolBuilders);
        if (StrUtil.isBlank(content.toString()) && toolCalls.isEmpty()) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                    "模型既没有产出正文也没有请求工具，finish_reason=" + finishReason);
        }
        return new AiReply(content.toString(), usage[0], usage[1],
                toolCalls.isEmpty() ? null : toolCalls);
    }

    private static void accumulateToolCalls(JsonNode toolCalls, Map<Integer, ToolCallBuilder> builders) {
        for (JsonNode call : toolCalls) {
            int index = call.has("index") ? call.path("index").asInt() : builders.size();
            ToolCallBuilder builder = builders.computeIfAbsent(index, key -> new ToolCallBuilder());
            String id = call.path("id").asText("");
            if (StrUtil.isNotBlank(id)) {
                builder.id = id;
            }
            JsonNode function = call.path("function");
            String name = function.path("name").asText("");
            if (StrUtil.isNotBlank(name)) {
                builder.name = name;
            }
            JsonNode argumentsNode = function.path("arguments");
            // 部分 OpenAI 兼容实现会把 arguments 直接给成 JSON 对象而非字符串
            builder.arguments.append(argumentsNode.isObject() || argumentsNode.isArray()
                    ? argumentsNode.toString() : argumentsNode.asText(""));
        }
    }

    private static List<ToolCall> buildToolCalls(Map<Integer, ToolCallBuilder> builders) {
        if (builders.isEmpty()) {
            return Collections.emptyList();
        }
        List<ToolCall> result = new ArrayList<>();
        for (ToolCallBuilder builder : builders.values()) {
            if (StrUtil.isNotBlank(builder.name)) {
                result.add(new ToolCall(builder.id, builder.name, normalizeArguments(builder.arguments.toString())));
            }
        }
        return result;
    }

    private static final class ToolCallBuilder {
        private String id = "";
        private String name = "";
        private final StringBuilder arguments = new StringBuilder();
    }

    /**
     * 工具入参必须是合法 JSON 字符串：空串 / 非法片段统一归一为 "{}"。
     * 否则下一轮回传历史 tool_calls 时，DashScope（qwen）会直接 400：
     * The "function.arguments" parameter ... must be in JSON format。
     */
    static String normalizeArguments(String arguments) {
        if (StrUtil.isBlank(arguments)) {
            return "{}";
        }
        try {
            JsonNode node = MAPPER.readTree(arguments);
            if (node == null || node.isNull()) {
                return "{}";
            }
            return node.toString();
        } catch (JsonProcessingException e) {
            log.warn("工具入参不是合法 JSON，归一为空对象：{}", StrUtil.maxLength(arguments, 100));
            return "{}";
        }
    }

    String buildRequestBody(AiPrompt prompt) {
        return buildRequestBody(prompt, false);
    }

    String buildRequestBody(AiPrompt prompt, boolean stream) {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", config.getModel());
        body.put("max_tokens", config.getMaxTokens());
        if (stream) {
            body.put("stream", true);
            body.putObject("stream_options").put("include_usage", true);
        }
        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", prompt.getSystem());
        messages.addObject().put("role", "user").put("content", prompt.getUser());
        return body.toString();
    }

    /**
     * 多轮 + 工具调用的请求体。tools 为空时不带 tools 字段（部分模型在空数组下行为不一致）。
     */
    String buildChatRequestBody(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions options) {
        return buildChatRequestBody(messages, tools, options, false);
    }

    String buildChatRequestBody(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions options,
                                boolean stream) {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", config.getModel());
        body.put("max_tokens", options != null && options.getMaxTokens() != null
                ? options.getMaxTokens() : config.getMaxTokens());
        if (stream) {
            body.put("stream", true);
            body.putObject("stream_options").put("include_usage", true);
        }
        if (options != null && options.getTemperature() != null) {
            body.put("temperature", options.getTemperature());
        }
        ArrayNode msgArr = body.putArray("messages");
        for (ChatMessage msg : messages) {
            msgArr.add(toMessageNode(msg));
        }
        if (tools != null && !tools.isEmpty()) {
            ArrayNode toolsArr = body.putArray("tools");
            for (ToolDef def : tools) {
                ObjectNode tool = toolsArr.addObject();
                tool.put("type", "function");
                ObjectNode fn = tool.putObject("function");
                fn.put("name", def.getName());
                fn.put("description", def.getDescription());
                // parameters 必须是 JSON 对象：把 schema 字符串解析后嵌入
                fn.set("parameters", parseSchema(def.getInputSchema()));
            }
        }
        return body.toString();
    }

    private ObjectNode toMessageNode(ChatMessage msg) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("role", msg.getRole().value());
        if (msg.getContent() != null) {
            node.put("content", msg.getContent());
        }
        if (msg.getRole() == ChatRole.ASSISTANT && msg.getToolCalls() != null && !msg.getToolCalls().isEmpty()) {
            ArrayNode tcArr = node.putArray("tool_calls");
            for (ToolCall tc : msg.getToolCalls()) {
                ObjectNode tcNode = tcArr.addObject();
                tcNode.put("id", tc.getId());
                tcNode.put("type", "function");
                ObjectNode fn = tcNode.putObject("function");
                fn.put("name", tc.getName());
                // DashScope 等兼容端点要求 arguments 必须是合法 JSON 字符串，空串会报
                // invalid_parameter_error: The "function.arguments" ... must be in JSON format
                fn.put("arguments", normalizeArguments(tc.getArguments()));
            }
        }
        if (msg.getRole() == ChatRole.TOOL) {
            node.put("tool_call_id", StrUtil.nullToEmpty(msg.getToolCallId()));
            node.put("name", StrUtil.nullToEmpty(msg.getName()));
        }
        return node;
    }

    private JsonNode parseSchema(String schema) {
        if (StrUtil.isBlank(schema)) {
            return MAPPER.createObjectNode();
        }
        try {
            return MAPPER.readTree(schema);
        } catch (JsonProcessingException e) {
            log.warn("工具 inputSchema 不是合法 JSON，回退为空对象：{}", StrUtil.maxLength(schema, 100));
            return MAPPER.createObjectNode();
        }
    }

    /**
     * 503 在 Google 这里是容量信号（high demand）不是故障，429 是配额，都值得退避再来一次；
     * 400/401 是请求本身或 key 的问题，重试只会浪费预算。
     */
    static boolean isRetryable(int statusCode) {
        return statusCode == 429 || statusCode == 500 || statusCode == 502 || statusCode == 503;
    }

    static AiReply parseResponse(String json) {
        JsonNode root = readRoot(json);
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        if (content.isMissingNode() || content.isNull() || StrUtil.isBlank(content.asText())) {
            String finishReason = root.path("choices").path(0).path("finish_reason").asText("unknown");
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型没有产出正文，finish_reason=" + finishReason);
        }
        JsonNode usage = root.path("usage");
        return new AiReply(content.asText(),
                usage.path("prompt_tokens").asInt(0),
                usage.path("completion_tokens").asInt(0));
    }

    /**
     * chat 响应解析：允许 content 为空（模型只请求了工具调用），此时返回带 toolCalls 的 AiReply；
     * content 与 toolCalls 都为空才视为异常。
     */
    static AiReply parseChatResponse(String json) {
        JsonNode root = readRoot(json);
        JsonNode message = root.path("choices").path(0).path("message");
        String content = message.path("content").asText("");
        List<ToolCall> toolCalls = parseToolCalls(message.path("tool_calls"));
        if (StrUtil.isBlank(content) && toolCalls.isEmpty()) {
            String finishReason = root.path("choices").path(0).path("finish_reason").asText("unknown");
            throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                    "模型既没有产出正文也没有请求工具，finish_reason=" + finishReason);
        }
        JsonNode usage = root.path("usage");
        return new AiReply(content,
                usage.path("prompt_tokens").asInt(0),
                usage.path("completion_tokens").asInt(0),
                toolCalls.isEmpty() ? null : toolCalls);
    }

    private static List<ToolCall> parseToolCalls(JsonNode toolCallsNode) {
        if (toolCallsNode.isMissingNode() || !toolCallsNode.isArray() || toolCallsNode.isEmpty()) {
            return Collections.emptyList();
        }
        List<ToolCall> result = new ArrayList<>();
        for (JsonNode tc : toolCallsNode) {
            String id = tc.path("id").asText("");
            JsonNode fn = tc.path("function");
            String name = fn.path("name").asText("");
            JsonNode argsNode = fn.path("arguments");
            String arguments = normalizeArguments(argsNode.isObject() || argsNode.isArray()
                    ? argsNode.toString() : argsNode.asText(""));
            if (StrUtil.isNotBlank(name)) {
                result.add(new ToolCall(id, name, arguments));
            }
        }
        return result;
    }

    private static JsonNode readRoot(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型响应不是合法 JSON");
        }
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

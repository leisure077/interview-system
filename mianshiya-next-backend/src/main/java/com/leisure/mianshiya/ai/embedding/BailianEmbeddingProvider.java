package com.leisure.mianshiya.ai.embedding;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.exception.BusinessException;
import com.leisure.mianshiya.common.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 百炼 embedding provider：走 OpenAI 兼容 /embeddings 端点（text-embedding-v3，1024 维）。
 * <p>
 * 与 {@link com.leisure.mianshiya.ai.GeminiAiProvider} 同一套协议适配思路：
 * <ul>
 *   <li>key 只从环境变量注入（AI_EMBEDDING_API_KEY），不写默认值、不进日志；没给 key 启动失败。</li>
 *   <li>请求形态：POST {model, input, dimensions}，响应 data[0].embedding。</li>
 *   <li>索引构建是离线批量场景，失败直接抛业务异常（构建方自己重试）；
 *       在线检索路径的失败由 RagRetrievalService 捕获降级为纯 BM25，不阻断对话。</li>
 * </ul>
 * 注意：切换 provider 或模型维度后向量空间不可比，必须 AI_RAG_FULL_BUILD_ON_START=true 重建索引。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai.embedding", name = "provider", havingValue = "bailian")
public class BailianEmbeddingProvider implements EmbeddingProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AiProperties.Embedding config;
    private final HttpClient httpClient;

    public BailianEmbeddingProvider(AiProperties aiProperties) {
        this.config = aiProperties.getEmbedding();
        if (StrUtil.isBlank(config.getApiKey())) {
            throw new IllegalStateException(
                    "mianshiya.ai.embedding.provider=bailian 但 AI_EMBEDDING_API_KEY 为空：key 只走环境变量，不落仓库");
        }
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        log.info("Bailian embedding provider 装配完成：model={}, dims={}, endpoint={}",
                config.getModel(), config.getDims(), config.getBaseUrl());
    }

    @Override
    public List<Float> embed(String text) {
        String input = text == null ? "" : text.trim();
        if (input.isEmpty()) {
            input = " ";
        }
        if (input.length() > config.getMaxTextLength()) {
            input = input.substring(0, config.getMaxTextLength());
        }
        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", config.getModel());
        body.put("input", input);
        body.put("dimensions", config.getDims());
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.getBaseUrl()))
                .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + config.getApiKey())
                .header(com.leisure.mianshiya.config.TraceContext.HEADER, com.leisure.mianshiya.config.TraceContext.current())
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "embedding 调用被中断");
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "embedding 网络异常：" + e.getMessage());
        }
        if (response.statusCode() != 200) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "embedding 调用失败 HTTP "
                    + response.statusCode() + " " + StrUtil.maxLength(response.body(), 200));
        }
        return parse(response.body());
    }

    List<Float> parse(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode vector = root.path("data").path(0).path("embedding");
            if (!vector.isArray() || vector.isEmpty()) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "embedding 响应缺少 data[0].embedding");
            }
            List<Float> result = new ArrayList<>(vector.size());
            for (JsonNode node : vector) {
                result.add(node.floatValue());
            }
            if (result.size() != config.getDims()) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                        "embedding 维度不一致：期望 " + config.getDims() + " 实际 " + result.size());
            }
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "embedding 响应不是合法 JSON");
        }
    }

    @Override
    public int dims() {
        return config.getDims();
    }
}

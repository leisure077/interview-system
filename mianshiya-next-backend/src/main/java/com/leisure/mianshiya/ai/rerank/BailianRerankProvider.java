package com.leisure.mianshiya.ai.rerank;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.exception.BusinessException;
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
 * 百炼 gte-rerank provider：DashScope 原生 text-rerank 协议。
 * <p>
 * 协议形态（与 embedding 的 OpenAI 兼容协议不同，这里必须用 DashScope 原生端点）：
 * <pre>
 * POST {baseUrl}
 * Authorization: Bearer {apiKey}
 * { "model": "gte-rerank",
 *   "input": { "query": "...", "documents": ["...", "..."] },
 *   "parameters": { "top_n": N, "return_documents": false } }
 * → { "output": { "results": [ { "index": 0, "relevance_score": 0.97 }, ... ] } }
 * </pre>
 * key 只从环境变量注入（AI_RERANK_API_KEY）。精排是在线路径，失败直接抛异常，
 * 由 RagRetrievalService 降级回 RRF 排序——rerank 是增强，不是检索链路的单点。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai.rerank", name = "provider", havingValue = "bailian")
public class BailianRerankProvider implements RerankProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AiProperties.Rerank config;

    private final HttpClient httpClient;

    public BailianRerankProvider(AiProperties aiProperties) {
        this.config = aiProperties.getRerank();
        if (StrUtil.isBlank(config.getApiKey())) {
            throw new IllegalStateException(
                    "mianshiya.ai.rerank.provider=bailian 但 AI_RERANK_API_KEY 为空：key 只走环境变量，不落仓库");
        }
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        log.info("Bailian rerank provider 装配完成：model={}, endpoint={}", config.getModel(), config.getBaseUrl());
    }

    @Override
    public List<RerankResult> rerank(String query, List<String> documents) {
        if (documents == null || documents.isEmpty()) {
            return new ArrayList<>();
        }
        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", config.getModel());
        ObjectNode input = body.putObject("input");
        input.put("query", StrUtil.maxLength(StrUtil.nullToEmpty(query), config.getMaxDocLength()));
        ArrayNode docs = input.putArray("documents");
        for (String doc : documents) {
            docs.add(StrUtil.maxLength(StrUtil.nullToEmpty(doc), config.getMaxDocLength()));
        }
        ObjectNode params = body.putObject("parameters");
        params.put("top_n", documents.size());
        params.put("return_documents", false);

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
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "rerank 调用被中断");
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "rerank 网络异常：" + e.getMessage());
        }
        if (response.statusCode() != 200) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "rerank 调用失败 HTTP "
                    + response.statusCode() + " " + StrUtil.maxLength(response.body(), 200));
        }
        return parse(response.body(), documents.size());
    }

    List<RerankResult> parse(String json, int docCount) {
        try {
            JsonNode results = MAPPER.readTree(json).path("output").path("results");
            if (!results.isArray() || results.isEmpty()) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "rerank 响应缺少 output.results");
            }
            List<RerankResult> list = new ArrayList<>(results.size());
            for (JsonNode node : results) {
                int index = node.path("index").asInt(-1);
                if (index < 0 || index >= docCount) {
                    continue;
                }
                list.add(new RerankResult(index, node.path("relevance_score").asDouble(0.0)));
            }
            list.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));
            return list;
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "rerank 响应不是合法 JSON");
        }
    }

    @Override
    public String providerName() {
        return "bailian";
    }

    @Override
    public String modelCode() {
        return config.getModel();
    }
}

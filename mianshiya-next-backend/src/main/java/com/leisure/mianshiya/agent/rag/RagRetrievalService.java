package com.leisure.mianshiya.agent.rag;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.ai.embedding.EmbeddingProvider;
import com.leisure.mianshiya.ai.rerank.RerankProvider;
import com.leisure.mianshiya.constant.RedisConstant;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.action.search.SearchRequest;
import org.elasticsearch.action.search.SearchResponse;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.RestHighLevelClient;
import org.elasticsearch.index.query.QueryBuilder;
import org.elasticsearch.index.query.QueryBuilders;
import org.elasticsearch.script.Script;
import org.elasticsearch.script.ScriptType;
import org.elasticsearch.search.SearchHit;
import org.elasticsearch.search.builder.SearchSourceBuilder;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 混合检索：BM25 top20 + 向量 top20 → 应用层 RRF 合并 → top-K。
 * <p>
 * 任何一步失败都降级（向量失败走纯 BM25，全部失败返回空），RAG 故障不能阻断对话。
 * 结果按「query + 排除题 + topK」缓存 5 分钟。
 * <p>
 * ES 未部署时跳过装配。
 */
@Slf4j
@Service
public class RagRetrievalService {

    private static final int CANDIDATE_SIZE = 20;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Resource
    private RestHighLevelClient restHighLevelClient;

    @Resource
    private EmbeddingProvider embeddingProvider;

    @Resource
    private AiProperties aiProperties;

    @Resource
    private RedissonClient redissonClient;

    /**
     * 精排 provider（可选装配）：rerank.enabled=true 且 provider 可用时走「RRF 候选 → 精排 → topK」
     */
    @Autowired(required = false)
    private RerankProvider rerankProvider;

    public List<RagHit> search(String query, Long excludeQuestionId) {
        if (query == null || query.trim().isEmpty()) {
            return Collections.emptyList();
        }
        long totalStart = System.nanoTime();
        String indexName = aiProperties.getRag().getIndexName();
        int topK = aiProperties.getRag().getTopK();
        boolean rerankActive = isRerankActive();
        // 缓存键带上 rerank 模式及其参数：开关/候选数/模型变更后不能命中旧模式的缓存
        String rerankSignature = rerankActive
                ? "rerank:" + rerankProvider.modelCode() + ":" + aiProperties.getRerank().getCandidateSize()
                : "rrf";
        String cacheKey = RedisConstant.getAiRagCacheKey(indexName,
                hash(query + "|" + excludeQuestionId + "|" + topK + "|" + rerankSignature));
        List<RagHit> cached = readCache(cacheKey);
        if (cached != null) {
            log.debug("[RAG] cache hit, query.len={}, topK={}, rerank={}", query.length(), topK, rerankActive);
            return cached;
        }
        List<RagHit> result = new ArrayList<>();
        try {
            long bm25Start = System.nanoTime();
            List<RagHit> bm25 = bm25Search(indexName, query);
            bm25 = filterExcluded(bm25, excludeQuestionId);
            long bm25Ms = (System.nanoTime() - bm25Start) / 1_000_000;

            long vecStart = System.nanoTime();
            List<RagHit> vector = vectorSearch(indexName, query);
            vector = filterExcluded(vector, excludeQuestionId);
            long vecMs = (System.nanoTime() - vecStart) / 1_000_000;

            int fetchSize = rerankActive ? aiProperties.getRerank().getCandidateSize() : topK;
            long rrfStart = System.nanoTime();
            result = rrfMerge(bm25, vector, fetchSize);
            long rrfMs = (System.nanoTime() - rrfStart) / 1_000_000;

            long rerankMs = 0;
            if (rerankActive && result.size() > 1) {
                long rrStart = System.nanoTime();
                result = rerankWithFallback(query, result, topK);
                rerankMs = (System.nanoTime() - rrStart) / 1_000_000;
            }
            for (RagHit hit : result) {
                hit.setCurrentQuestion(excludeQuestionId != null
                        && excludeQuestionId.equals(hit.getQuestionId()));
            }
            long totalMs = (System.nanoTime() - totalStart) / 1_000_000;
            log.info("[RAG] query.len={} rerank={} candidates={}→{} bm25={}ms vec={}ms rrf={}ms rerank={}ms total={}ms",
                    query.length(), rerankActive, fetchSize, result.size(), bm25Ms, vecMs, rrfMs, rerankMs, totalMs);
        } catch (Exception e) {
            log.warn("RAG 检索失败，降级为空结果：{}", e.getMessage());
        }
        writeCache(cacheKey, result);
        return result;
    }

    boolean isRerankActive() {
        return aiProperties.getRerank().isEnabled() && rerankProvider != null;
    }

    /**
     * 精排：RRF 候选整体送交叉编码重排，取 topK；任何异常都退回 RRF 排序（精排是增强，不是单点）。
     * 重排后 hit.score 为 rerank 相关性分（便于评测/排查），RRF 分不再保留。
     */
    List<RagHit> rerankWithFallback(String query, List<RagHit> candidates, int topK) {
        try {
            List<String> docs = new ArrayList<>(candidates.size());
            for (RagHit hit : candidates) {
                docs.add(StrUtil.nullToEmpty(hit.getTitle()) + "\n" + StrUtil.nullToEmpty(hit.getChunkText()));
            }
            List<RerankProvider.RerankResult> ranked = rerankProvider.rerank(query, docs);
            List<RagHit> result = new ArrayList<>();
            for (RerankProvider.RerankResult item : ranked) {
                if (result.size() >= topK) {
                    break;
                }
                RagHit hit = candidates.get(item.getIndex());
                hit.setScore(item.getScore());
                result.add(hit);
            }
            // 精排返回不全（服务端截断）时，用 RRF 尾部补齐，保证 topK 稳定
            if (result.size() < topK) {
                for (RagHit hit : candidates) {
                    if (result.size() >= topK) {
                        break;
                    }
                    if (!result.contains(hit)) {
                        result.add(hit);
                    }
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("rerank 精排失败，退回 RRF 排序：{}", e.getMessage());
            return candidates.size() > topK ? new ArrayList<>(candidates.subList(0, topK)) : candidates;
        }
    }

    /**
     * 从检索结果里排除指定 questionId 的所有 chunks。
     * 之前只做 currentQuestion 标记不做过滤，导致题目自己霸榜 topK。
     */
    private List<RagHit> filterExcluded(List<RagHit> hits, Long excludeQuestionId) {
        if (excludeQuestionId == null || hits == null || hits.isEmpty()) {
            return hits;
        }
        List<RagHit> out = new ArrayList<>(hits.size());
        for (RagHit hit : hits) {
            if (hit.getQuestionId() == null || !excludeQuestionId.equals(hit.getQuestionId())) {
                out.add(hit);
            }
        }
        return out;
    }

    public List<RagHit> bm25Search(String indexName, String query) throws Exception {
        QueryBuilder queryBuilder = QueryBuilders.boolQuery()
                .should(QueryBuilders.matchQuery("chunkText", query))
                .should(QueryBuilders.matchQuery("title", query).boost(2f))
                .minimumShouldMatch(1);
        return executeSearch(indexName, queryBuilder);
    }

    public List<RagHit> vectorSearch(String indexName, String query) throws Exception {
        List<Float> vector = embeddingProvider.embed(query);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("queryVector", vector);
        Script script = new Script(ScriptType.INLINE, "painless",
                "cosineSimilarity(params.queryVector, 'embedding') + 1.0", params);
        QueryBuilder queryBuilder = QueryBuilders.scriptScoreQuery(QueryBuilders.matchAllQuery(), script);
        return executeSearch(indexName, queryBuilder);
    }

    private List<RagHit> executeSearch(String indexName, QueryBuilder queryBuilder) throws Exception {
        SearchSourceBuilder sourceBuilder = new SearchSourceBuilder()
                .query(queryBuilder)
                .size(CANDIDATE_SIZE)
                .fetchSource(new String[]{"questionId", "title", "chunkType", "chunkText"}, null);
        SearchRequest request = new SearchRequest(indexName).source(sourceBuilder);
        SearchResponse response = restHighLevelClient.search(request, RequestOptions.DEFAULT);
        List<RagHit> hits = new ArrayList<>();
        for (SearchHit searchHit : response.getHits().getHits()) {
            Map<String, Object> source = searchHit.getSourceAsMap();
            RagHit hit = new RagHit();
            hit.setQuestionId(source.get("questionId") == null ? null
                    : Long.valueOf(String.valueOf(source.get("questionId"))));
            hit.setTitle(source.get("title") == null ? null : String.valueOf(source.get("title")));
            hit.setChunkType(source.get("chunkType") == null ? null : String.valueOf(source.get("chunkType")));
            hit.setChunkText(source.get("chunkText") == null ? "" : String.valueOf(source.get("chunkText")));
            hit.setScore(searchHit.getScore());
            hits.add(hit);
        }
        return hits;
    }

    /**
     * Reciprocal Rank Fusion：两路排名各贡献 1/(k+rank)，无需归一化不同量纲的分数
     */
    public List<RagHit> rrfMerge(List<RagHit> bm25, List<RagHit> vector, int topK) {
        int k = aiProperties.getRag().getRrfK();
        Map<String, RagHit> merged = new LinkedHashMap<>();
        Map<String, Double> scores = new LinkedHashMap<>();
        accumulate(bm25, k, merged, scores);
        accumulate(vector, k, merged, scores);
        List<Map.Entry<String, Double>> ranked = new ArrayList<>(scores.entrySet());
        ranked.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<RagHit> result = new ArrayList<>();
        for (Map.Entry<String, Double> entry : ranked) {
            if (result.size() >= topK) {
                break;
            }
            RagHit hit = merged.get(entry.getKey());
            hit.setScore(entry.getValue());
            result.add(hit);
        }
        return result;
    }

    private void accumulate(List<RagHit> hits, int k, Map<String, RagHit> merged, Map<String, Double> scores) {
        if (hits == null) {
            return;
        }
        for (int i = 0; i < hits.size(); i++) {
            RagHit hit = hits.get(i);
            String key = hit.getQuestionId() + "|" + hit.getChunkType() + "|"
                    + (hit.getChunkText() == null ? "" : hit.getChunkText().hashCode());
            merged.putIfAbsent(key, hit);
            scores.merge(key, 1.0 / (k + i + 1), Double::sum);
        }
    }

    private List<RagHit> readCache(String key) {
        try {
            RBucket<String> bucket = redissonClient.getBucket(key);
            String json = bucket.get();
            if (json == null) {
                return null;
            }
            return MAPPER.readValue(json, new TypeReference<List<RagHit>>() {
            });
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCache(String key, List<RagHit> hits) {
        try {
            RBucket<String> bucket = redissonClient.getBucket(key);
            bucket.set(MAPPER.writeValueAsString(hits), aiProperties.getRag().getCacheTtlSeconds(), TimeUnit.SECONDS);
        } catch (Exception e) {
            log.debug("RAG 结果缓存写入失败：{}", e.getMessage());
        }
    }

    private String hash(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(text.hashCode());
        }
    }
}

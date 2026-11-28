package com.leisure.mianshiya.agent.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.ai.embedding.EmbeddingProvider;
import com.leisure.mianshiya.model.entity.Question;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.action.bulk.BulkRequest;
import org.elasticsearch.action.index.IndexRequest;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.RestHighLevelClient;
import org.elasticsearch.client.indices.CreateIndexRequest;
import org.elasticsearch.client.indices.GetIndexRequest;
import org.elasticsearch.client.indices.GetMappingsRequest;
import org.elasticsearch.client.indices.GetMappingsResponse;
import org.elasticsearch.index.query.QueryBuilders;
import org.elasticsearch.index.reindex.DeleteByQueryRequest;
import org.elasticsearch.xcontent.XContentType;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 题目切片索引：<b>question_chunk_v1</b>。
 * <p>
 * mapping 用原生 JSON 建：dense_vector 在 Spring Data ES 4.4 的注解里表达不了，且
 * {@code index=false} 是精确 script_score 检索的前提（7.x 的 ANN 仅支持 index=true 的实验特性）。
 * <p>
 * ES 未部署时跳过装配。
 */
@Slf4j
@Service
public class RagIndexService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Resource
    private RestHighLevelClient restHighLevelClient;

    @Resource
    private EmbeddingProvider embeddingProvider;

    @Resource
    private AiProperties aiProperties;

    private final QuestionChunker chunker = new QuestionChunker();

    private volatile boolean indexEnsured = false;

    public String indexName() {
        return aiProperties.getRag().getIndexName();
    }

    public synchronized void ensureIndex() {
        if (indexEnsured) {
            return;
        }
        try {
            GetIndexRequest getIndexRequest = new GetIndexRequest(indexName());
            boolean exists = restHighLevelClient.indices().exists(getIndexRequest, RequestOptions.DEFAULT);
            if (!exists) {
                CreateIndexRequest createIndexRequest = new CreateIndexRequest(indexName());
                createIndexRequest.source(mappingJson(), XContentType.JSON);
                restHighLevelClient.indices().create(createIndexRequest, RequestOptions.DEFAULT);
                log.info("RAG 索引已创建：{}", indexName());
            } else {
                // 维度 fail-fast 校验：历史索引可能是旧 EmbeddingProvider 的维度（如 mock 768），
                // 维度不匹配时新块写入会被 ES 全部拒绝且只在 bulk 响应里报错，极易静默丢数据。
                // 这里显式比对并抛错，提示删除索引后全量重建。
                int expectedDims = embeddingProvider.dims();
                int indexDims = readIndexDims();
                if (indexDims != expectedDims) {
                    throw new IllegalStateException(String.format(
                            "RAG 索引 %s 向量维度不匹配：索引为 %d 维，当前 EmbeddingProvider 为 %d 维。"
                                    + "向量空间不可比，请删除索引后设置 AI_RAG_FULL_BUILD_ON_START=true 全量重建。",
                            indexName(), indexDims, expectedDims));
                }
            }
            indexEnsured = true;
        } catch (Exception e) {
            log.warn("RAG 索引初始化失败：{}", e.getMessage());
        }
    }

    /** 读取现有索引 embedding 字段的 dims，读取失败返回 -1（跳过校验，不阻断主链路） */
    private int readIndexDims() {
        try {
            GetMappingsRequest request = new GetMappingsRequest().indices(indexName());
            GetMappingsResponse response = restHighLevelClient.indices().getMapping(request, RequestOptions.DEFAULT);
            org.elasticsearch.cluster.metadata.MappingMetadata metadata = response.mappings().get(indexName());
            if (metadata == null) {
                return -1;
            }
            Object properties = metadata.sourceAsMap().get("properties");
            Object embedding = properties == null ? null : castMap(properties).get("embedding");
            Object dims = embedding == null ? null : castMap(embedding).get("dims");
            return dims == null ? -1 : Integer.parseInt(String.valueOf(dims));
        } catch (Exception e) {
            log.warn("RAG 索引 mapping 读取失败（跳过维度校验）：{}", e.getMessage());
            return -1;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return value == null ? Map.of() : (Map<String, Object>) value;
    }

    /**
     * 重建单题切片：先按 questionId 删旧块，再写新块。题目变更 / 全量构建都走这里。
     */
    public int rebuild(long questionId, Question question) {
        try {
            ensureIndex();
            deleteByQuestionId(questionId);
            if (question == null) {
                return 0;
            }
            List<QuestionChunk> chunks = chunker.chunk(question);
            if (chunks.isEmpty()) {
                return 0;
            }
            BulkRequest bulkRequest = new BulkRequest();
            for (int i = 0; i < chunks.size(); i++) {
                QuestionChunk chunk = chunks.get(i);
                Map<String, Object> doc = new HashMap<>();
                doc.put("questionId", chunk.getQuestionId());
                doc.put("title", chunk.getTitle());
                doc.put("tags", chunk.getTags());
                doc.put("chunkType", chunk.getChunkType());
                doc.put("chunkText", chunk.getChunkText());
                doc.put("embedding", embeddingProvider.embed(chunk.getTitle() + "\n" + chunk.getChunkText()));
                doc.put("updateTime", question.getUpdateTime() == null
                        ? null : formatDate(question.getUpdateTime()));
                IndexRequest indexRequest = new IndexRequest(indexName())
                        .id(questionId + "_" + chunk.getChunkType() + "_" + i)
                        .source(MAPPER.writeValueAsString(doc), XContentType.JSON);
                bulkRequest.add(indexRequest);
            }
            restHighLevelClient.bulk(bulkRequest, RequestOptions.DEFAULT);
            log.info("题目 {} 重建切片 {} 块", questionId, chunks.size());
            return chunks.size();
        } catch (Exception e) {
            log.warn("题目 {} 切片重建失败：{}", questionId, e.getMessage());
            return 0;
        }
    }

    public void deleteByQuestionId(long questionId) {
        try {
            ensureIndex();
            DeleteByQueryRequest request = new DeleteByQueryRequest(indexName());
            request.setQuery(QueryBuilders.termQuery("questionId", questionId));
            restHighLevelClient.deleteByQuery(request, RequestOptions.DEFAULT);
        } catch (Exception e) {
            log.warn("题目 {} 旧切片删除失败：{}", questionId, e.getMessage());
        }
    }

    /**
     * 该题目在索引中是否已有切片（全量构建断点续跑用）。
     * 读取失败按 false 处理（宁可重复构建，不可漏构建）。
     */
    public boolean hasChunks(long questionId) {
        try {
            ensureIndex();
            org.elasticsearch.action.search.SearchRequest request =
                    new org.elasticsearch.action.search.SearchRequest(indexName());
            request.source(new org.elasticsearch.search.builder.SearchSourceBuilder()
                    .query(QueryBuilders.termQuery("questionId", questionId))
                    .size(0));
            return restHighLevelClient.search(request, RequestOptions.DEFAULT)
                    .getHits().getTotalHits().value > 0;
        } catch (Exception e) {
            log.warn("题目 {} 切片存在性检查失败（按未索引处理）：{}", questionId, e.getMessage());
            return false;
        }
    }

    private String mappingJson() throws Exception {
        int dims = embeddingProvider.dims();
        Map<String, Object> properties = new HashMap<>();
        properties.put("questionId", mapOf("type", "long"));
        properties.put("title", mapOf("type", "text", "analyzer", "ik_max_word", "search_analyzer", "ik_smart"));
        properties.put("tags", mapOf("type", "keyword"));
        properties.put("chunkType", mapOf("type", "keyword"));
        properties.put("chunkText", mapOf("type", "text", "analyzer", "ik_max_word", "search_analyzer", "ik_smart"));
        properties.put("embedding", mapOf("type", "dense_vector", "dims", dims, "index", false));
        properties.put("updateTime", mapOf("type", "date", "format", "yyyy-MM-dd HH:mm:ss"));

        Map<String, Object> mappings = new HashMap<>();
        mappings.put("properties", properties);
        Map<String, Object> body = new HashMap<>();
        body.put("settings", mapOf("number_of_shards", 1, "number_of_replicas", 0));
        body.put("mappings", mappings);
        return MAPPER.writeValueAsString(body);
    }

    private Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }

    private String formatDate(java.util.Date date) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(date);
    }

    public List<String> describeChunks(Question question) {
        List<String> descriptions = new ArrayList<>();
        for (QuestionChunk chunk : chunker.chunk(question)) {
            descriptions.add(chunk.getChunkType() + ":" + chunk.getChunkText().length());
        }
        return descriptions;
    }
}

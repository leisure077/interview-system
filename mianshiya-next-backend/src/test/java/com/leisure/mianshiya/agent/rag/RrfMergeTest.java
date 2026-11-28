package com.leisure.mianshiya.agent.rag;

import com.leisure.mianshiya.ai.AiProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * RRF 融合：两路排名各贡献 1/(k+rank)，同一切片取分数和，天然去重。
 */
class RrfMergeTest {

    private RagRetrievalService service;

    @BeforeEach
    void setUp() {
        AiProperties properties = new AiProperties();
        properties.getRag().setRrfK(60);
        service = new RagRetrievalService();
        ReflectionTestUtils.setField(service, "aiProperties", properties);
    }

    @Test
    void hitInBothListsShouldRankFirst() {
        RagHit a = hit(1L, "CONTENT", "A");
        RagHit b = hit(2L, "CONTENT", "B");
        RagHit c = hit(3L, "CONTENT", "C");

        List<RagHit> merged = service.rrfMerge(Arrays.asList(a, b), Arrays.asList(b, c), 5);

        assertEquals(3, merged.size());
        assertEquals(2L, merged.get(0).getQuestionId(), "两路都命中的切片必须排第一");
        // A 在 BM25 第 1 名（1/61），C 在向量第 2 名（1/62），A 应排在 C 前面
        assertEquals(1L, merged.get(1).getQuestionId());
        assertEquals(3L, merged.get(2).getQuestionId());
    }

    @Test
    void sameChunkShouldNotBeDuplicated() {
        RagHit a = hit(1L, "CONTENT", "同一段内容");

        List<RagHit> merged = service.rrfMerge(Collections.singletonList(a),
                Collections.singletonList(hit(1L, "CONTENT", "同一段内容")), 5);

        assertEquals(1, merged.size());
        assertEquals(2.0 / 61, merged.get(0).getScore(), 1e-9);
    }

    @Test
    void topKShouldLimitResultSize() {
        List<RagHit> merged = service.rrfMerge(
                Arrays.asList(hit(1L, "CONTENT", "A"), hit(2L, "CONTENT", "B")),
                Arrays.asList(hit(3L, "CONTENT", "C"), hit(4L, "CONTENT", "D")), 2);

        assertEquals(2, merged.size());
    }

    @Test
    void nullListsShouldBeTreatedAsEmpty() {
        assertEquals(0, service.rrfMerge(null, null, 5).size());
    }

    private RagHit hit(Long questionId, String chunkType, String text) {
        RagHit hit = new RagHit();
        hit.setQuestionId(questionId);
        hit.setChunkType(chunkType);
        hit.setChunkText(text);
        return hit;
    }
}

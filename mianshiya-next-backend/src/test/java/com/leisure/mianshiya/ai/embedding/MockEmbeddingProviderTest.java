package com.leisure.mianshiya.ai.embedding;

import com.leisure.mianshiya.ai.AiProperties;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * mock embedding 的确定性：同文本同向量、L2 归一、空文本为零向量。
 * 它不保证语义相似，只负责让「写索引 → 检索 → 引用」链路可端到端验证。
 */
class MockEmbeddingProviderTest {

    private MockEmbeddingProvider provider(int dims) {
        AiProperties properties = new AiProperties();
        properties.getRag().setDims(dims);
        MockEmbeddingProvider provider = new MockEmbeddingProvider();
        ReflectionTestUtils.setField(provider, "aiProperties", properties);
        return provider;
    }

    @Test
    void sameTextShouldProduceSameVector() {
        MockEmbeddingProvider provider = provider(64);

        assertEquals(provider.embed("JVM 垃圾回收"), provider.embed("JVM 垃圾回收"));
    }

    @Test
    void differentTextShouldProduceDifferentVector() {
        MockEmbeddingProvider provider = provider(64);

        assertNotEquals(provider.embed("JVM 垃圾回收"), provider.embed("MySQL 索引下推"));
    }

    @Test
    void vectorShouldBeNormalizedAndRespectDims() {
        List<Float> vector = provider(32).embed("线程池核心参数");

        assertEquals(32, vector.size());
        double norm = 0;
        for (float value : vector) {
            norm += value * value;
        }
        assertEquals(1.0, Math.sqrt(norm), 1e-4, "非空文本必须 L2 归一");
    }

    @Test
    void blankTextShouldReturnZeroVector() {
        List<Float> vector = provider(16).embed("   ");

        assertEquals(16, vector.size());
        for (float value : vector) {
            assertEquals(0f, value);
        }
    }

    @Test
    void dimsShouldFallbackToDefaultWhenPropertiesMissing() {
        assertEquals(768, new MockEmbeddingProvider().dims());
    }
}

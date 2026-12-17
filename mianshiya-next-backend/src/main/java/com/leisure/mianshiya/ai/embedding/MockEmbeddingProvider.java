package com.leisure.mianshiya.ai.embedding;

import com.leisure.mianshiya.ai.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 本地确定性 embedding：字符三元组 SHA-256 有符号哈希到固定维度并 L2 归一。
 * <p>
 * 同文本永远得到同向量，能验证「写索引 → 检索 → 引用」链路完整；但它没有语义能力，
 * 相似文本不会得到相似向量，不能用来评估召回质量。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai.embedding", name = "provider", havingValue = "mock",
        matchIfMissing = true)
public class MockEmbeddingProvider implements EmbeddingProvider {

    @Resource
    private AiProperties aiProperties;

    @Override
    public List<Float> embed(String text) {
        int dims = dims();
        double[] vector = new double[dims];
        String normalized = text == null ? "" : text.trim().toLowerCase();
        if (normalized.isEmpty()) {
            return toFloats(vector);
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (int i = 0; i + 2 < normalized.length(); i++) {
                String trigram = normalized.substring(i, i + 3);
                byte[] hash = digest.digest(trigram.getBytes(StandardCharsets.UTF_8));
                int h = ((hash[0] & 0xff) << 24) | ((hash[1] & 0xff) << 16)
                        | ((hash[2] & 0xff) << 8) | (hash[3] & 0xff);
                int index = Math.floorMod(h, dims);
                double sign = (h & 1) == 0 ? 1.0 : -1.0;
                vector[index] += sign;
            }
        } catch (Exception e) {
            log.warn("mock embedding 计算失败，返回零向量：{}", e.getMessage());
        }
        return toFloats(normalize(vector));
    }

    @Override
    public int dims() {
        // 必须和 ES 索引 dense_vector.dims 一致！之前错读 Rag.dims（默认 768），
        // 但索引建的时候用的是 Embedding.dims（默认 1024），导致 cosineSimilarity all shards failed。
        return aiProperties == null || aiProperties.getEmbedding() == null
                ? 1024 : aiProperties.getEmbedding().getDims();
    }

    private double[] normalize(double[] vector) {
        double sum = 0;
        for (double v : vector) {
            sum += v * v;
        }
        if (sum == 0) {
            return vector;
        }
        double norm = Math.sqrt(sum);
        for (int i = 0; i < vector.length; i++) {
            vector[i] /= norm;
        }
        return vector;
    }

    private List<Float> toFloats(double[] vector) {
        List<Float> result = new ArrayList<>(vector.length);
        for (double v : vector) {
            result.add((float) v);
        }
        return result;
    }
}

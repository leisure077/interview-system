package com.leisure.mianshiya.ai.embedding;

import java.util.List;

/**
 * 文本向量化抽象。
 * <p>
 * 一期用 {@link MockEmbeddingProvider} 跑通索引与检索链路；接真实 embedding 服务时新增实现类、
 * 切换 {@code mianshiya.ai.embedding.provider}，并重建索引（新旧向量不可比）。
 */
public interface EmbeddingProvider {

    /**
     * 向量化单条文本
     */
    List<Float> embed(String text);

    /**
     * 向量维度，必须与 ES 索引 dense_vector.dims 一致
     */
    int dims();
}

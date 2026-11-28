package com.leisure.mianshiya.ai.rerank;

import java.util.List;

/**
 * 精排 provider 防腐层：输入 query 与候选文档，输出按相关性降序的（原始下标, 分数）。
 * <p>
 * 调用方（RagRetrievalService）负责失败降级回 RRF 排序，provider 自身只做协议适配、抛异常。
 */
public interface RerankProvider {

    /**
     * @param query     用户查询
     * @param documents 候选文档文本（顺序即原始下标）
     * @return 按相关性降序；每个结果携带 documents 中的原始下标与相关性分数
     */
    List<RerankResult> rerank(String query, List<String> documents);

    /**
     * provider 名称（落日志 / 评测标注用）
     */
    String providerName();

    /**
     * 模型编码
     */
    String modelCode();

    class RerankResult {

        private final int index;

        private final double score;

        public RerankResult(int index, double score) {
            this.index = index;
            this.score = score;
        }

        public int getIndex() {
            return index;
        }

        public double getScore() {
            return score;
        }
    }
}

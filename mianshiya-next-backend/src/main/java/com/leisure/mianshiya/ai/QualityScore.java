package com.leisure.mianshiya.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * AI 答案 5 维质量评分。
 * <p>
 * 所有维度统一 0-100 整数，null 表示"未评"（该维度不适用 / 打分失败）。
 * 总分为加权合成（relevance 0.3 + accuracy 0.25 + completeness 0.2 + structure 0.15 + citation 0.1），
 * 仅当所有维度都非 null 时才有值。
 * <p>
 * 纯规则打分器零成本、mock/provider 都能跑；后续可替换为模型打分，DTO 不动。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QualityScore {

    /** 相关性：答案是否在回答用户问题（query-answer 词汇重叠 + 覆盖度） */
    private Integer relevance;

    /** 准确性：事实是否正确（规则打不到时 null，可升级为模型判定） */
    private Integer accuracy;

    /** 完整性：有没有覆盖关键点（答案长度 + 关键信息点覆盖度） */
    private Integer completeness;

    /** 结构化：有没有 Markdown 标题/列表/代码块 */
    private Integer structure;

    /** 引用覆盖：有没有引用 RAG 检索到的片段（content 里带【题目 qid】） */
    private Integer citation;

    /** 加权总分（所有维度非 null 时自动计算） */
    private Double totalScore;

    /** 打分耗时毫秒 */
    private Long costMs;

    /** 规则版本号（改打分逻辑时 bump，便于结果追溯） */
    private String version;

    /** 打分时间戳 */
    private Instant scoredAt;

    /**
     * 加权总分：relevance 0.3 + accuracy 0.25 + completeness 0.2 + structure 0.15 + citation 0.1
     * 任一维度为 null 时返回 null，不做"部分平均"——避免把缺失维度默认为 0 拉低总分。
     */
    public QualityScore computeTotal() {
        if (relevance == null || accuracy == null || completeness == null
                || structure == null || citation == null) {
            return this;
        }
        double raw = relevance * 0.30 + accuracy * 0.25 + completeness * 0.20
                + structure * 0.15 + citation * 0.10;
        this.totalScore = Math.round(raw * 100) / 100.0;
        return this;
    }

    /** 给前端/Debug 看的维度 Map（key=维度英文名，value=分数） */
    public Map<String, Integer> dimensionMap() {
        Map<String, Integer> m = new HashMap<>();
        m.put("relevance", relevance);
        m.put("accuracy", accuracy);
        m.put("completeness", completeness);
        m.put("structure", structure);
        m.put("citation", citation);
        return m;
    }
}

package com.leisure.mianshiya.ai;

import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * AI 答案 5 维质量评分 —— 纯规则实现。
 * <p>
 * 零成本、不额外调模型、mock/provider 都能跑。适合作为质量基线和回归测试的自动化验收。
 * 生产环境可替换或升级为模型打分（AiScorer 接口抽象后），DTO {@link QualityScore} 不动。
 * <p>
 * 任一维度规则打不到时返回 null（如 accuracy），不强行给分避免噪声拉低总分。
 */
@Slf4j
@Component
public class QualityScorer {

    private static final String VERSION = "rule-v1";

    /**
     * 对最终答复打 5 维分。任一维度规则不适用 → null。
     *
     * @param query  用户原始问题（相关性维度用），可为 null
     * @param answer 模型最终答复，不能为空
     * @return 5 维分数 + 加权总分，永远非 null
     */
    public QualityScore score(String query, String answer) {
        long t0 = System.currentTimeMillis();
        QualityScore s = QualityScore.builder()
                .relevance(scoreRelevance(query, answer))
                .accuracy(null)           // 规则版打不到，留给模型版
                .completeness(scoreCompleteness(answer))
                .structure(scoreStructure(answer))
                .citation(scoreCitation(answer))
                .version(VERSION)
                .scoredAt(Instant.now())
                .build();
        s.computeTotal();
        s.setCostMs(System.currentTimeMillis() - t0);
        return s;
    }

    // ------------------------------------------------------------
    // 各维度打分（0-100，null 表示规则不适用）
    // ------------------------------------------------------------

    /**
     * 相关性：query 和 answer 的字符三元组 overlap。
     * <p>
     * 纯规则近似——真实语义相关（同义词、隐含回答）打不到，这是规则版的局限。
     * 模型版可以做 true/false 判定后直接给 0 或 100。
     */
    Integer scoreRelevance(String query, String answer) {
        if (StrUtil.isBlank(query) || StrUtil.isBlank(answer)) {
            return null;
        }
        Set<String> qTrigrams = trigrams(query);
        Set<String> aTrigrams = trigrams(answer);
        if (qTrigrams.isEmpty()) {
            return null;
        }
        int overlap = 0;
        for (String t : qTrigrams) {
            if (aTrigrams.contains(t)) {
                overlap++;
            }
        }
        double ratio = (double) overlap / qTrigrams.size();
        // 指数放大：overlap 5% 给 40 分，20% 给 80 分
        double normalized = Math.min(1.0, ratio * 4.0);
        return (int) Math.round(normalized * 100);
    }

    /**
     * 准确性：规则版打不到（需要模型事实核验）。
     * 留空让下游看 totalScore 时自然感知——只对有值维度加权。
     */
    Integer scoreAccuracy() {
        return null;
    }

    /**
     * 完整性：答案长度（字数）+ 分段数 + 关键词覆盖。
     * <p>
     * 纯启发式——面试题讲解一般需要 400+ 字、至少 2 个分段才算完整。
     */
    Integer scoreCompleteness(String answer) {
        if (StrUtil.isBlank(answer)) {
            return 0;
        }
        int len = answer.length();
        int paragraphs = answer.split("\n\\s*\n").length;
        // 300 字以下明显不完整，800 字以上给满
        double lengthScore = Math.min(1.0, Math.max(0.0, (len - 300) / 500.0));
        // 至少 2 个分段给 60，4 个以上给 100
        double paraScore = Math.min(1.0, Math.max(0.0, (paragraphs - 1) / 3.0));
        double raw = lengthScore * 0.6 + paraScore * 0.4;
        return (int) Math.round(raw * 100);
    }

    /**
     * 结构化：Markdown 标题、有序/无序列表、代码块。
     * 这些元素对"面试题讲解"特别重要——分点清晰比一坨文字好。
     */
    Integer scoreStructure(String answer) {
        if (StrUtil.isBlank(answer)) {
            return 0;
        }
        String a = answer;
        int features = 0;
        if (a.contains("##") || a.contains("# ")) features++;                       // 标题
        if (hasLineStart(a, "-", "*", "+")) features++;                              // 无序列表
        if (hasOrderedList(a)) features++;                                           // 有序列表
        if (a.contains("```")) features++;                                           // 代码块
        if (a.contains("`") && !a.contains("```")) features++;                       // 行内代码
        // 5 个特征给满，0 个给 20（一坨文字不是 0 分，可能内容本身不错）
        double raw = Math.min(1.0, features / 5.0);
        return features == 0 ? 20 : (int) Math.round(raw * 100);
    }

    /** 检查答案里是否有以 marker 开头的行（Markdown 列表标记） */
    private boolean hasLineStart(String text, String... markers) {
        for (String line : text.split("\\n")) {
            String trimmed = line.trim();
            for (String m : markers) {
                if (trimmed.startsWith(m + " ") || trimmed.startsWith(m)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 检查是否有 "数字. 空格 内容" 格式的有序列表项 */
    private boolean hasOrderedList(String text) {
        for (String line : text.split("\\n")) {
            if (line.trim().matches("\\d+\\.\\s+.*")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 引用覆盖：答案里有没有引用 RAG 检索到的片段。
     * <p>
     * RAG 片段在系统提示里被包成 "【题目 {qid}：{title}｜{chunkType}】{text}"，
     * 好的回答应该引用至少 1 个。
     */
    Integer scoreCitation(String answer) {
        if (StrUtil.isBlank(answer)) {
            return 0;
        }
        // 匹配 "【题目" 或直接引用 questionId
        int citedChunks = 0;
        int idx = 0;
        while ((idx = answer.indexOf("【题目", idx)) >= 0) {
            citedChunks++;
            idx += 4;
        }
        if (citedChunks == 0) {
            // 可能用不同格式引用，检查有没有 "题目" + 数字
            int altCite = 0;
            int j = 0;
            while ((j = answer.indexOf("题目", j)) >= 0) {
                // 往后看 10 个字符内有没有数字或 "qid"
                String after = answer.substring(j, Math.min(answer.length(), j + 10));
                if (after.matches("题目\\s*[:：]?\\s*\\d.*") || after.contains("qid")) {
                    altCite++;
                }
                j += 2;
            }
            citedChunks = altCite;
        }
        if (citedChunks == 0) {
            return 20;  // 没引用但答案可能自己会，给点底分
        }
        // 1 个引用 50，2 个 75，3+ 给满
        double raw = citedChunks >= 3 ? 1.0 : (citedChunks == 2 ? 0.75 : 0.5);
        return (int) Math.round(raw * 100);
    }

    // ------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------

    /** 字符三元组集合（简化版：用连续 3 个字符滑窗，覆盖中英文） */
    Set<String> trigrams(String text) {
        String normalized = text == null ? "" : text.trim().toLowerCase().replaceAll("\\s+", "");
        Set<String> set = new HashSet<>();
        for (int i = 0; i + 2 < normalized.length(); i++) {
            set.add(normalized.substring(i, i + 3));
        }
        return set;
    }
}

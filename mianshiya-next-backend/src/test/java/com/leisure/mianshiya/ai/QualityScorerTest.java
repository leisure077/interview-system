package com.leisure.mianshiya.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * QualityScorer 规则打分器验证。
 * <p>
 * 规则打分是确定性的（同 query/answer 出同分数），不需要 mock provider、不需要网络。
 * 模型打分版上线后可在此测试上扩用例，DTO 不动。
 */
class QualityScorerTest {

    private QualityScorer scorer;

    @BeforeEach
    void setUp() {
        scorer = new QualityScorer();
    }

    @Test
    void wellStructuredAnswerShouldScoreHigh() {
        String query = "synchronized 和 ReentrantLock 有什么区别？";
        String answer = """
                ## 核心区别
                
                两者都是可重入锁，核心差异：
                
                1. **synchronized** 是 JVM 级别的内建关键字
                2. **ReentrantLock** 是 JDK 提供的 API
                
                ## 适用场景
                
                - synchronized 适合简单的同步场景
                - ReentrantLock 支持公平锁、可中断、多条件队列
                
                ```java
                synchronized(this) {
                    // 临界区
                }
                ```
                
                【题目 45：Java 并发基础｜ANALYSIS】
                参考题库中关于锁的对比分析。
                """;

        QualityScore s = scorer.score(query, answer);

        assertNotNull(s);
        assertNotNull(s.getStructure(), "结构化必须非 null");
        assertTrue(s.getStructure() >= 80, "有标题+列表+代码块，结构化应 >=80，实际 " + s.getStructure());
        assertNotNull(s.getCitation());
        assertTrue(s.getCitation() >= 50, "有引用，引用度应 >=50");
        assertTrue(s.getCompleteness() >= 40, "长答案多段落，完整性应 >=40");
        assertNull(s.getAccuracy(), "规则版打不到准确性，必须是 null");
        assertNull(s.getTotalScore(), "有 null 维度时 totalScore 必须 null");
        assertNotNull(s.getVersion());
        assertTrue(s.getCostMs() != null && s.getCostMs() >= 0);
    }

    @Test
    void messyShortAnswerShouldScoreLow() {
        String query = "什么是 HashMap？";
        String answer = "HashMap 是哈希表。";

        QualityScore s = scorer.score(query, answer);

        assertEquals(20, s.getStructure(), "一坨文字给底分 20");
        assertTrue(s.getCitation() <= 20, "短答案没引用，引用度很低");
        assertTrue(s.getCompleteness() <= 30, "太短，完整性很低");
    }

    @Test
    void emptyAnswerShouldScoreZeroOrNull() {
        QualityScore s = scorer.score("测试", "");
        assertEquals(0, s.getStructure());
        assertEquals(0, s.getCompleteness());
        assertEquals(0, s.getCitation());
        assertNull(s.getRelevance()); // 空 answer → trigram 空 → null
    }

    @Test
    void nullQueryShouldNotBreakRelevance() {
        QualityScore s = scorer.score(null, "有内容的答案");
        // query null → relevance 规则返回 null，其他维度正常打
        assertNull(s.getRelevance());
        assertNotNull(s.getCompleteness());
        assertNotNull(s.getStructure());
    }

    @Test
    void totalScoreShouldBeNullWhenAnyDimensionMissing() {
        // accuracy 永远是 null → totalScore 必须 null
        QualityScore s = scorer.score("q", "a");
        assertNull(s.getTotalScore(), "accuracy=null 时 totalScore 必须 null");
    }

    @Test
    void dimensionMapShouldReturnAllFive() {
        QualityScore s = scorer.score("query", """
                ## 标题
                - 条目一
                - 条目二
                【题目 1】引用
                这是一段有结构、有引用、内容够长的答案，所以完整性应该也不错。""");

        java.util.Map<String, Integer> map = s.dimensionMap();
        assertEquals(5, map.size());
        assertTrue(map.containsKey("relevance"));
        assertTrue(map.containsKey("accuracy"));
        assertTrue(map.containsKey("completeness"));
        assertTrue(map.containsKey("structure"));
        assertTrue(map.containsKey("citation"));
    }
}

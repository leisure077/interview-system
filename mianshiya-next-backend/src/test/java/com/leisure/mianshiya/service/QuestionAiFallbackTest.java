package com.leisure.mianshiya.service;

import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.model.vo.QuestionAiAnalysisVO;
import com.leisure.mianshiya.service.impl.QuestionAiAnalysisServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 熔断降级用的静态题解。
 * <p>
 * 降级内容必须能看出来路：provider 标成 fallback，token 留空。
 * 报 0 token 会被读成「这个模型不要钱」，成本对账时是更难查的错误。
 */
class QuestionAiFallbackTest {

    private QuestionAiAnalysisServiceImpl newService() {
        QuestionAiAnalysisServiceImpl service = new QuestionAiAnalysisServiceImpl();
        AiProperties properties = new AiProperties();
        properties.setPromptVersion("v1");
        ReflectionTestUtils.setField(service, "aiProperties", properties);
        return service;
    }

    @Test
    void shouldMarkFallbackAndReuseBankAnswer() {
        Question question = new Question();
        question.setId(1001L);
        question.setAnswer("变量提升只是声明被提前，赋值仍然留在原地。现代项目用 let/const 基本可以绕开这类问题。");
        question.setAnswerAnalysis("暂时性死区意味着声明之前访问会直接抛 ReferenceError。块级作用域让变量的生命周期更好推理。");

        QuestionAiAnalysisVO vo = newService().buildStaticAnswer(question);

        assertEquals(QuestionAiAnalysisService.FALLBACK_PROVIDER, vo.getProvider());
        // 降级内容和提示词约定的是同一个骨架，用户不会看到结构突然换掉
        assertTrue(vo.getContent().contains("## 一句话结论"), "缺少一句话结论一节");
        assertTrue(vo.getContent().contains("## 要点展开"), "缺少要点展开一节");
        assertTrue(vo.getContent().contains("## 面试追问方向"), "缺少面试追问方向一节");
        assertTrue(vo.getContent().contains("- "), "题解没有被拆成列表条目");
        assertTrue(vo.getContent().contains("已被熔断"), "正文里没有说明这是降级内容");
        assertNull(vo.getInputTokens());
        assertNull(vo.getOutputTokens());
    }

    @Test
    void shouldNotInventFollowUpQuestionsWhenDegraded() {
        Question question = new Question();
        question.setId(1003L);
        question.setAnswer("二分查找的前提是区间具有单调性，而不是数组一定有序。");
        question.setAnswerAnalysis("循环不变量决定边界更新写法。区间开闭定义必须全程保持一致。");

        QuestionAiAnalysisVO vo = newService().buildStaticAnswer(question);

        // 追问要靠模型生成，降级时没有；这一节必须明说没有，不能凭空编问题
        assertTrue(vo.getContent().contains("不含追问"), "追问一节没有如实说明降级内容为空");
        long bullets = vo.getContent().lines().filter(line -> line.startsWith("- ")).count();
        assertTrue(bullets <= 5, "要点条数超过了提示词约定的 5 条上限：" + bullets);
    }

    @Test
    void shouldStillAnswerWhenQuestionHasNoAnswer() {
        Question question = new Question();
        question.setId(1002L);

        QuestionAiAnalysisVO vo = newService().buildStaticAnswer(question);

        assertTrue(vo.getContent().contains("暂时没有可用题解"));
        assertTrue(vo.getContent().contains("## 一句话结论"), "空题解也要给同一个骨架");
        assertEquals(QuestionAiAnalysisService.FALLBACK_PROVIDER, vo.getProvider());
    }
}

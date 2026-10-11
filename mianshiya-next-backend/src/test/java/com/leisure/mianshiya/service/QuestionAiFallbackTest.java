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
        question.setAnswer("参考答案正文");
        question.setAnswerAnalysis("答案解析正文");

        QuestionAiAnalysisVO vo = newService().buildStaticAnswer(question);

        assertEquals(QuestionAiAnalysisService.FALLBACK_PROVIDER, vo.getProvider());
        assertTrue(vo.getContent().contains("参考答案正文"));
        assertTrue(vo.getContent().contains("答案解析正文"));
        assertTrue(vo.getContent().contains("已被熔断"), "正文里没有说明这是降级内容");
        assertNull(vo.getInputTokens());
        assertNull(vo.getOutputTokens());
    }

    @Test
    void shouldStillAnswerWhenQuestionHasNoAnswer() {
        Question question = new Question();
        question.setId(1002L);

        QuestionAiAnalysisVO vo = newService().buildStaticAnswer(question);

        assertTrue(vo.getContent().contains("暂时没有可用题解"));
        assertEquals(QuestionAiAnalysisService.FALLBACK_PROVIDER, vo.getProvider());
    }
}

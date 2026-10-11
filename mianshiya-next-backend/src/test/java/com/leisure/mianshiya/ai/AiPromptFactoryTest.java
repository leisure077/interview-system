package com.leisure.mianshiya.ai;

import com.leisure.mianshiya.model.entity.Question;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 提示词组装的两个可回归性质：题面一定要真的进提示词，超长题解一定要被截断。
 */
class AiPromptFactoryTest {

    private AiPromptFactory newFactory(String version) {
        AiProperties properties = new AiProperties();
        properties.setPromptVersion(version);
        return new AiPromptFactory(properties);
    }

    @Test
    void shouldCarryQuestionTitleAndAnswerIntoPrompt() {
        Question question = new Question();
        question.setTitle("线程池的拒绝策略有哪些？");
        question.setTags("[\"Java\",\"并发\"]");
        question.setAnswer("AbortPolicy 直接抛异常…");
        question.setAnswerAnalysis("");
        AiPrompt prompt = newFactory("v1").build(question);

        assertTrue(prompt.getUser().contains("线程池的拒绝策略有哪些？"), "题面没进提示词");
        assertTrue(prompt.getUser().contains("AbortPolicy"), "参考题解没进提示词");
        // 没有解析时填占位符，不能留个空字段让模型猜
        assertTrue(prompt.getUser().contains("已有解析：（无）"));
        assertTrue(prompt.getSystem().contains("不要编造题面里没有的事实"));
    }

    @Test
    void shouldClipOverlongAnswerToProtectInputTokens() {
        Question question = new Question();
        question.setTitle("长题解");
        StringBuilder longAnswer = new StringBuilder();
        for (int i = 0; i < 10000; i++) {
            longAnswer.append('答');
        }
        question.setAnswer(longAnswer.toString());
        AiPrompt prompt = newFactory("v1").build(question);

        assertTrue(prompt.getUser().length() < 3000,
                "超长题解没有被截断，输入 token 会顶到天花板：" + prompt.getUser().length());
        assertTrue(prompt.getUser().contains("已截断"));
    }

    @Test
    void shouldExposeConfiguredPromptVersion() {
        // 版本号进缓存 key 和唯一键，所以它必须能从配置改，而不是写死在代码里
        assertEquals("v2", newFactory("v2").promptVersion());
    }
}

package com.leisure.mianshiya.guard;

import com.leisure.mianshiya.service.QuestionFilterService;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 内容校验白名单必须来自 QuestionFilterService（题型/岗位映射并集），不另维护列表。
 */
class QuestionContentGuardTest {

    private QuestionContentGuard guard() {
        QuestionFilterService filterService = mock(QuestionFilterService.class);
        when(filterService.getAllowedTags()).thenReturn(new LinkedHashSet<>(Arrays.asList("Java", "算法", "测试")));
        return new QuestionContentGuard(filterService);
    }

    @Test
    void tagsAllInWhitelistShouldPass() {
        assertTrue(guard().validateQuestionTags(Arrays.asList("Java", "算法")).isEmpty());
    }

    @Test
    void unknownOrBlankTagShouldBeReported() {
        List<String> illegal = guard().validateQuestionTags(Arrays.asList("Java", "魔法", " "));
        assertEquals(2, illegal.size());
        assertTrue(illegal.contains("魔法"));
    }

    @Test
    void nullTagsShouldPass() {
        assertTrue(guard().validateQuestionTags(null).isEmpty());
        assertTrue(guard().validateQuestionTags(Collections.emptyList()).isEmpty());
    }

    @Test
    void contentMustBeNonBlankAndNotTooLong() {
        QuestionContentGuard guard = guard();
        assertTrue(guard.validateContent("线程池的核心参数有哪些？"));
        assertFalse(guard.validateContent(""));
        assertFalse(guard.validateContent("   "));
        assertFalse(guard.validateContent(new String(new char[5001]).replace('\0', 'x')));
    }
}

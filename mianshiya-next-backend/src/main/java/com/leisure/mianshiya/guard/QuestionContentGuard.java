package com.leisure.mianshiya.guard;

import com.leisure.mianshiya.service.QuestionFilterService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 题目内容校验（预留）：tags 白名单 + 题干/答案基础校验。
 * <p>
 * 白名单不单独维护，直接取 {@link QuestionFilterService#getAllowedTags()}（题型/岗位映射的并集），
 * 保证分类映射与内容校验只有一份事实源。
 * <p>
 * 本期不做加题（AI/MCP 只建空题库），本类不接入任何调用链；下期 createQuestion 启用时直接复用。
 */
@Component
public class QuestionContentGuard {

    /** 题干 / 答案长度上限，防止超长内容挤爆上下文 */
    private static final int MAX_CONTENT_LENGTH = 5000;

    private final QuestionFilterService questionFilterService;

    public QuestionContentGuard(QuestionFilterService questionFilterService) {
        this.questionFilterService = questionFilterService;
    }

    /**
     * 校验标签是否都在白名单内，返回非法标签；空列表表示全部合法
     */
    public List<String> validateQuestionTags(List<String> tags) {
        List<String> illegal = new ArrayList<>();
        if (tags == null || tags.isEmpty()) {
            return illegal;
        }
        Set<String> allowed = questionFilterService.getAllowedTags();
        for (String tag : tags) {
            String normalized = StringUtils.trimToNull(tag);
            if (normalized == null || !allowed.contains(normalized)) {
                illegal.add(tag);
            }
        }
        return illegal;
    }

    /**
     * 题干 / 答案基础校验：非空且不超长
     */
    public boolean validateContent(String content) {
        return StringUtils.isNotBlank(content) && content.length() <= MAX_CONTENT_LENGTH;
    }
}

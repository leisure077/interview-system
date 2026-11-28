package com.leisure.mianshiya.agent;

import cn.hutool.core.util.StrUtil;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.service.QuestionService;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Set;

/**
 * 取题工具：默认只返回题面，不返回答案；提示级别 ≥2 才附带答案摘要。
 * 防止模型在 L0/L1 阶段直接把答案漏给用户。
 */
@Component
public class GetQuestionTool implements Tool {

    @Resource
    private QuestionService questionService;

    @Override
    public String name() {
        return "get_question";
    }

    @Override
    public String description() {
        return "获取题目原文（标题、标签、题面）。需要确认题目内容时使用；不会返回完整答案。";
    }

    @Override
    public String inputSchema() {
        return "{\"type\":\"object\",\"properties\":{\"questionId\":{\"type\":\"number\",\"description\":\"题目 id，不传则取当前会话题目\"}}}";
    }

    @Override
    public Set<AgentSessionType> supportedTypes() {
        return java.util.EnumSet.of(AgentSessionType.SOLVE);
    }

    @Override
    public ToolResult execute(ToolContext context) {
        Long questionId = context.getSession() == null ? null : context.getSession().getQuestionId();
        Object argId = context.getArgs().get("questionId");
        if (argId != null) {
            try {
                questionId = Long.valueOf(String.valueOf(argId));
            } catch (NumberFormatException e) {
                return ToolResult.fail("questionId 非法");
            }
        }
        if (questionId == null) {
            return ToolResult.fail("当前会话没有关联题目");
        }
        Question question = questionService.getQuestionWithCache(questionId);
        if (question == null) {
            return ToolResult.fail("题目不存在：" + questionId);
        }
        int hintLevel = context.getSession() == null || context.getSession().getHintLevel() == null
                ? 0 : context.getSession().getHintLevel();
        StringBuilder sb = new StringBuilder();
        sb.append("题目 id：").append(question.getId()).append('\n');
        sb.append("标题：").append(StrUtil.nullToEmpty(question.getTitle())).append('\n');
        sb.append("标签：").append(StrUtil.nullToEmpty(question.getTags())).append('\n');
        sb.append("题面：").append(StrUtil.nullToEmpty(question.getContent())).append('\n');
        if (hintLevel >= 2 && StrUtil.isNotBlank(question.getAnswer())) {
            sb.append("答案摘要（提示级别 >=2 可见）：")
                    .append(StrUtil.maxLength(question.getAnswer(), 800)).append('\n');
        }
        return ToolResult.ok(sb.toString());
    }
}

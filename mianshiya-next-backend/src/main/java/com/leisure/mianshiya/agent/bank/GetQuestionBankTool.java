package com.leisure.mianshiya.agent.bank;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.leisure.mianshiya.agent.AgentSessionType;
import com.leisure.mianshiya.agent.Tool;
import com.leisure.mianshiya.agent.ToolContext;
import com.leisure.mianshiya.agent.ToolResult;
import com.leisure.mianshiya.model.entity.QuestionBank;
import com.leisure.mianshiya.model.entity.QuestionBankQuestion;
import com.leisure.mianshiya.service.QuestionBankQuestionService;
import com.leisure.mianshiya.service.QuestionBankService;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 题库详情工具：按 id 返回题库基本信息与题目数。
 */
@Component
public class GetQuestionBankTool implements Tool {

    @Resource
    private QuestionBankService questionBankService;

    @Resource
    private QuestionBankQuestionService questionBankQuestionService;

    @Override
    public String name() {
        return "get_question_bank";
    }

    @Override
    public String description() {
        return "根据题库 id 获取题库详情（标题、描述、题目数、练习链接）。用户指定了某个题库时使用。";
    }

    @Override
    public String inputSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"id\":{\"type\":\"number\",\"description\":\"题库 id\"}},\"required\":[\"id\"]}";
    }

    @Override
    public Set<AgentSessionType> supportedTypes() {
        return EnumSet.of(AgentSessionType.BANK);
    }

    @Override
    public ToolResult execute(ToolContext context) {
        try {
            Object rawId = context.getArgs() == null ? null : context.getArgs().get("id");
            if (rawId == null) {
                return ToolResult.fail("缺少参数 id");
            }
            long id;
            try {
                id = Long.parseLong(String.valueOf(rawId).trim());
            } catch (NumberFormatException e) {
                return ToolResult.fail("id 非法");
            }
            QuestionBank bank = questionBankService.getById(id);
            if (bank == null) {
                return ToolResult.fail("题库不存在：" + id);
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", bank.getId());
            payload.put("title", bank.getTitle());
            payload.put("description", StrUtil.nullToEmpty(bank.getDescription()));
            payload.put("questionCount", questionBankQuestionService.count(
                    new QueryWrapper<QuestionBankQuestion>().eq("questionBankId", bank.getId())));
            payload.put("url", "/bank/" + bank.getId());
            return ToolResult.ok(JSON.toJSONString(payload));
        } catch (Exception e) {
            return ToolResult.fail("查询题库失败：" + e.getMessage());
        }
    }
}

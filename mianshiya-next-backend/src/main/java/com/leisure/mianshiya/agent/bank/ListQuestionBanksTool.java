package com.leisure.mianshiya.agent.bank;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.leisure.mianshiya.agent.AgentSessionType;
import com.leisure.mianshiya.agent.Tool;
import com.leisure.mianshiya.agent.ToolContext;
import com.leisure.mianshiya.agent.ToolResult;
import com.leisure.mianshiya.model.dto.questionBank.QuestionBankQueryRequest;
import com.leisure.mianshiya.model.entity.QuestionBank;
import com.leisure.mianshiya.model.entity.QuestionBankQuestion;
import com.leisure.mianshiya.service.QuestionBankQuestionService;
import com.leisure.mianshiya.service.QuestionBankService;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 题库列表工具：按关键词检索题库，返回可渲染为卡片的精简结构（id/标题/描述/题目数/链接）。
 * <p>
 * 站内 BANK 会话与 MCP 端点共用这一个实现。
 */
@Component
public class ListQuestionBanksTool implements Tool {

    /** 未指定条数时的默认返回量 */
    private static final int DEFAULT_LIMIT = 5;

    /** 单次返回上限，避免一次灌给模型过多结果 */
    private static final int MAX_LIMIT = 10;

    @Resource
    private QuestionBankService questionBankService;

    @Resource
    private QuestionBankQuestionService questionBankQuestionService;

    @Override
    public String name() {
        return "list_question_banks";
    }

    @Override
    public String description() {
        return "按关键词检索题库，返回题库 id、标题、描述、题目数与练习链接。推荐题库、了解平台有哪些题库时使用。";
    }

    @Override
    public String inputSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"keyword\":{\"type\":\"string\",\"description\":\"检索关键词，如 Java、算法、测试；不传则按创建时间返回最新题库\"},"
                + "\"limit\":{\"type\":\"number\",\"description\":\"返回条数，默认 5，最大 10\"}}}";
    }

    @Override
    public Set<AgentSessionType> supportedTypes() {
        return EnumSet.of(AgentSessionType.BANK);
    }

    @Override
    public ToolResult execute(ToolContext context) {
        try {
            String keyword = StrUtil.trimToNull(strArg(context, "keyword"));
            int limit = intArg(context, "limit", DEFAULT_LIMIT);
            limit = Math.max(1, Math.min(limit, MAX_LIMIT));

            QuestionBankQueryRequest request = new QuestionBankQueryRequest();
            request.setSearchText(keyword);
            request.setCurrent(1);
            request.setPageSize(limit);
            request.setSortField("createTime");
            request.setSortOrder("descend");
            Page<QuestionBank> page = questionBankService.page(new Page<>(1, limit),
                    questionBankService.getQueryWrapper(request));

            List<Map<String, Object>> items = new ArrayList<>();
            for (QuestionBank bank : page.getRecords()) {
                items.add(toItem(bank));
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("keyword", StrUtil.nullToEmpty(keyword));
            payload.put("total", page.getTotal());
            payload.put("items", items);
            return ToolResult.ok(JSON.toJSONString(payload));
        } catch (Exception e) {
            return ToolResult.fail("检索题库失败：" + e.getMessage());
        }
    }

    private Map<String, Object> toItem(QuestionBank bank) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", bank.getId());
        item.put("title", bank.getTitle());
        item.put("description", StrUtil.nullToEmpty(bank.getDescription()));
        item.put("questionCount", countQuestions(bank.getId()));
        item.put("url", "/bank/" + bank.getId());
        return item;
    }

    private long countQuestions(Long bankId) {
        if (bankId == null) {
            return 0L;
        }
        return questionBankQuestionService.count(
                new QueryWrapper<QuestionBankQuestion>().eq("questionBankId", bankId));
    }

    private static String strArg(ToolContext context, String key) {
        Object value = context.getArgs() == null ? null : context.getArgs().get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static int intArg(ToolContext context, String key, int defaultValue) {
        Object value = context.getArgs() == null ? null : context.getArgs().get(key);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}

package com.leisure.mianshiya.agent.bank;

import com.alibaba.fastjson.JSON;
import com.leisure.mianshiya.agent.AgentSessionType;
import com.leisure.mianshiya.agent.Tool;
import com.leisure.mianshiya.agent.ToolContext;
import com.leisure.mianshiya.agent.ToolResult;
import com.leisure.mianshiya.guard.QuestionBankCreator;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 建库工具：以当前登录用户身份创建题库（只建空壳，不灌题）。
 * <p>
 * 写入统一走 {@link QuestionBankCreator}，因此数量上限、限流、字段校验与审计
 * 与站内建库完全一致，工具层不另写规则。
 */
@Component
public class CreateQuestionBankTool implements Tool {

    @Resource
    private QuestionBankCreator questionBankCreator;

    @Override
    public String name() {
        return "create_question_bank";
    }

    @Override
    public String description() {
        return "为当前用户创建一个空题库（标题必填，可附一句描述），返回新题库 id 与练习链接。"
                + "只建空壳，不会往题库里加题。";
    }

    @Override
    public String inputSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"title\":{\"type\":\"string\",\"description\":\"题库标题\"},"
                + "\"description\":{\"type\":\"string\",\"description\":\"题库描述，可选\"}},"
                + "\"required\":[\"title\"]}";
    }

    @Override
    public Set<AgentSessionType> supportedTypes() {
        return EnumSet.of(AgentSessionType.BANK);
    }

    @Override
    public ToolResult execute(ToolContext context) {
        try {
            Object rawTitle = context.getArgs() == null ? null : context.getArgs().get("title");
            String title = rawTitle == null ? null : String.valueOf(rawTitle).trim();
            Object rawDescription = context.getArgs() == null ? null : context.getArgs().get("description");
            String description = rawDescription == null ? null : String.valueOf(rawDescription).trim();
            long id = questionBankCreator.create(context.getUserId(), title, description, null);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("title", title);
            payload.put("description", description == null ? "" : description);
            payload.put("url", "/bank/" + id);
            return ToolResult.ok(JSON.toJSONString(payload));
        } catch (Exception e) {
            return ToolResult.fail("创建题库失败：" + e.getMessage());
        }
    }
}

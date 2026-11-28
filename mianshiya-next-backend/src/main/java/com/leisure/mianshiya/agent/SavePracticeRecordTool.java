package com.leisure.mianshiya.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leisure.mianshiya.mapper.AiSolveRecordMapper;
import com.leisure.mianshiya.model.entity.AiSolveRecord;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Date;
import java.util.Set;

/**
 * 写陪练记录工具：有副作用，只允许在结束会话时调用一次（按 sessionId 唯一 upsert）。
 * 校验会话归属，避免跨用户写入。
 */
@Component
public class SavePracticeRecordTool implements Tool {

    @Resource
    private AiSolveRecordMapper aiSolveRecordMapper;

    @Override
    public String name() {
        return "save_practice_record";
    }

    @Override
    public String description() {
        return "保存本次陪练结果（是否解决、提示次数、耗时、AI 小结）。仅在结束会话时调用。";
    }

    @Override
    public String inputSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"solved\":{\"type\":\"boolean\",\"description\":\"用户是否解决了题目\"},"
                + "\"hintCount\":{\"type\":\"number\",\"description\":\"使用提示次数\"},"
                + "\"timeSpentMs\":{\"type\":\"number\",\"description\":\"陪练耗时毫秒\"},"
                + "\"review\":{\"type\":\"string\",\"description\":\"AI 陪练小结\"}}}";
    }

    @Override
    public Set<AgentSessionType> supportedTypes() {
        return java.util.EnumSet.of(AgentSessionType.SOLVE);
    }

    @Override
    public ToolResult execute(ToolContext context) {
        AgentSession session = context.getSession();
        if (session == null || session.getId() == null) {
            return ToolResult.fail("会话不存在");
        }
        if (context.getUserId() != session.getUserId()) {
            return ToolResult.fail("无权写入该会话的陪练记录");
        }
        AiSolveRecord record = aiSolveRecordMapper.selectOne(new LambdaQueryWrapper<AiSolveRecord>()
                .eq(AiSolveRecord::getSessionId, session.getId())
                .last("limit 1"));
        boolean insert = record == null;
        if (insert) {
            record = new AiSolveRecord();
            record.setSessionId(session.getId());
            record.setUserId(context.getUserId());
            record.setQuestionId(session.getQuestionId());
        }
        record.setHintLevel(session.getHintLevel());
        record.setSolved(parseBoolean(context.getArgs().get("solved")));
        record.setHintCount(parseInt(context.getArgs().get("hintCount")));
        record.setTimeSpentMs(parseLong(context.getArgs().get("timeSpentMs")));
        String review = context.getArgs().get("review") == null ? null : String.valueOf(context.getArgs().get("review"));
        if (StringUtils.isNotBlank(review)) {
            record.setAiReview(review);
        }
        if (insert) {
            aiSolveRecordMapper.insert(record);
        } else {
            aiSolveRecordMapper.updateById(record);
        }
        return ToolResult.ok("陪练记录已保存，sessionId=" + session.getId());
    }

    private int parseBoolean(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        String text = String.valueOf(value);
        return "true".equalsIgnoreCase(text) || "1".equals(text) ? 1 : 0;
    }

    private int parseInt(Object value) {
        try {
            return value == null ? 0 : Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private long parseLong(Object value) {
        try {
            return value == null ? 0L : Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}

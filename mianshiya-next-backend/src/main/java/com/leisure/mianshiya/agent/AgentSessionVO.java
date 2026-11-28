package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.ChatMessage;
import lombok.Data;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 会话详情 / 列表项视图。
 */
@Data
public class AgentSessionVO {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private String id;

    private String type;

    private String state;

    private String title;

    private Long questionId;

    private Integer hintLevel;

    private String provider;

    private String modelCode;

    private String promptVersion;

    private Integer totalInputTokens;

    private Integer totalOutputTokens;

    private Integer messageCount;

    private Integer stepCount;

    private String lastError;

    /**
     * 最后一条对话消息的预览（仅列表接口填充），让历史页能看出聊了什么
     */
    private String preview;

    private String createTime;

    private String updateTime;

    private List<ChatMessage> messages;

    private List<AgentStep> steps;

    public static AgentSessionVO objToVo(AgentSession session, List<ChatMessage> messages, List<AgentStep> steps) {
        AgentSessionVO vo = new AgentSessionVO();
        vo.setId(session.getId());
        vo.setType(session.getType() == null ? null : session.getType().name());
        vo.setState(session.getState() == null ? null : session.getState().name());
        vo.setTitle(session.getTitle());
        vo.setQuestionId(session.getQuestionId());
        vo.setHintLevel(session.getHintLevel());
        vo.setProvider(session.getProvider());
        vo.setModelCode(session.getModelCode());
        vo.setPromptVersion(session.getPromptVersion());
        vo.setTotalInputTokens(session.getTotalInputTokens());
        vo.setTotalOutputTokens(session.getTotalOutputTokens());
        vo.setMessageCount(session.getMessageCount());
        vo.setStepCount(session.getStepCount());
        vo.setLastError(session.getLastError());
        vo.setCreateTime(format(session.getCreatedAt()));
        vo.setUpdateTime(format(session.getUpdatedAt()));
        vo.setMessages(messages);
        vo.setSteps(steps);
        return vo;
    }

    private static String format(LocalDateTime time) {
        return time == null ? null : TIME_FORMATTER.format(time);
    }
}

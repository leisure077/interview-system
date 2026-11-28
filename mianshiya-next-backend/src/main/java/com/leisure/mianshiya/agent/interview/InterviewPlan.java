package com.leisure.mianshiya.agent.interview;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 面试计划：一次模拟面试的静态配置（岗位 / 抽中的题目 / 每题轮数）。
 * <p>
 * 序列化进 {@code ai_session.configJson}，随会话持久化——面试中途刷新页面、
 * 换设备继续，计划都不丢。注意：进行到第几题、当前处于主回答轮还是追问轮，
 * 不在这里存，而是由 {@link InterviewPlanState} 按会话消息数推导（见该类说明）。
 */
@Data
public class InterviewPlan {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private int version = 1;

    /** 面试岗位，如「Java 后端」 */
    private String position;

    /** 抽题标签过滤条件 */
    private List<String> tags = new ArrayList<>();

    /** 抽中的题目 id，按面试顺序 */
    private List<Long> questionIds = new ArrayList<>();

    /** 与 questionIds 一一对应的题目标题（快照，防题目后续改名影响报告可读性） */
    private List<String> questionTitles = new ArrayList<>();

    /** 每题回答轮数：主回答 + 追问 */
    private int roundsPerQuestion = 2;

    /**
     * 候选人简历正文快照（可选，已归一化并截断）。作为数据围栏进提示词：
     * 面试官结合简历里的项目/技术栈追问，报告里评估简历匹配度。
     */
    private String resumeText;

    /** 简历文件名（仅用于界面展示「已结合简历」） */
    private String resumeFileName;

    public String toJson() {
        try {
            return MAPPER.writeValueAsString(this);
        } catch (Exception e) {
            throw new IllegalStateException("面试计划序列化失败", e);
        }
    }

    /**
     * configJson 不是合法面试计划（旧会话 / 其他来源）时返回 null，调用方降级处理。
     */
    public static InterviewPlan fromJson(String configJson) {
        if (StringUtils.isBlank(configJson) || !configJson.contains("questionIds")) {
            return null;
        }
        try {
            return MAPPER.readValue(configJson, new TypeReference<InterviewPlan>() {
            });
        } catch (Exception e) {
            return null;
        }
    }

    public int questionCount() {
        return questionIds == null ? 0 : questionIds.size();
    }
}

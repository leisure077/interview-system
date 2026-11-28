package com.leisure.mianshiya.agent.practice;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;

/**
 * 专项练习计划：一次 AI 面试官带练的静态配置。
 * <p>
 * 序列化进 {@code ai_session.configJson}，随会话持久化：刷新页面、换设备继续练习，
 * 主题与岗位信息都不丢。进行到第几轮不在这里存，由会话消息数推导，避免状态双写。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class PracticePlan {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 配置格式版本，便于后续演进 */
    private int version = 1;

    /** 练习模式：TOPIC（主题带练）/ PREDICT（面试押题） */
    private String practiceMode;

    /** 主题编码（服务端白名单 key） */
    private String topicKey;

    /** 主题展示名（快照，防止后续改名影响历史会话可读性） */
    private String topicTitle;

    /** 岗位 / 公司 / 岗位描述（PREDICT 模式使用，用户输入，进提示前必须围栏） */
    private String context;

    public String toJson() {
        try {
            return MAPPER.writeValueAsString(this);
        } catch (Exception e) {
            throw new IllegalStateException("专项练习计划序列化失败", e);
        }
    }

    /**
     * 仅当 configJson 是本类写出的配置时才解析，旧会话 / 其他类型配置返回 null 由调用方降级。
     */
    public static PracticePlan fromJson(String configJson) {
        if (StringUtils.isBlank(configJson) || !configJson.contains("\"practiceMode\"")) {
            return null;
        }
        try {
            return MAPPER.readValue(configJson, new TypeReference<PracticePlan>() {
            });
        } catch (Exception e) {
            return null;
        }
    }

    @JsonIgnore
    public boolean isPredict() {
        return "PREDICT".equalsIgnoreCase(practiceMode);
    }
}

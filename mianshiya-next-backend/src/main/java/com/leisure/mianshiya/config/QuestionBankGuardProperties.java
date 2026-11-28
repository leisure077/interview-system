package com.leisure.mianshiya.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 题库防滥用参数，前缀 question.bank.guard。
 * <p>
 * 这里的字段初始化值只是「配置项初始值」，实际生效值来自 application.yml / Nacos，
 * 后续调阈值只改配置，不用改代码。
 */
@Data
@Component
@ConfigurationProperties(prefix = "question.bank.guard")
public class QuestionBankGuardProperties {

    /**
     * 每个用户最多可创建的题库数量
     */
    private int maxPerUser = 20;

    /**
     * 每个用户每分钟最多创建题库的次数
     */
    private int createPerMinute = 5;

    /**
     * 题库标题最大长度
     */
    private int titleMaxLength = 60;

    /**
     * 题库描述最大长度
     */
    private int descriptionMaxLength = 1024;
}

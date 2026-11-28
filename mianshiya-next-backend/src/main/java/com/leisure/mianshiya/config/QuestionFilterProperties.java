package com.leisure.mianshiya.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 题目筛选映射配置，前缀 question.filter。
 * <p>
 * 「做题类型 / 岗位」到 tags 的唯一事实源：前端下拉选项通过 /question/filters 读取，
 * 提交时只传 key，由后端解析为 tags。新增或调整分类只改配置，不改代码。
 */
@Data
@Component
@ConfigurationProperties(prefix = "question.filter")
public class QuestionFilterProperties {

    /**
     * 做题类型
     */
    private List<FilterOption> types = new ArrayList<>();

    /**
     * 岗位
     */
    private List<FilterOption> jobs = new ArrayList<>();

    @Data
    public static class FilterOption {

        /**
         * 唯一标识，前端提交时使用
         */
        private String key;

        /**
         * 展示名
         */
        private String label;

        /**
         * 命中该分类的标签集合（任一命中即算命中）
         */
        private List<String> tags = new ArrayList<>();

        /**
         * 是否为兼容项（兜底存量标签），前端可弱化展示
         */
        private boolean deprecated;
    }
}

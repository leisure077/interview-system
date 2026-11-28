package com.leisure.mianshiya.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 题目筛选选项（做题类型 / 岗位）
 */
@Data
public class QuestionFilterVO implements Serializable {

    /**
     * 做题类型
     */
    private List<Option> types = new ArrayList<>();

    /**
     * 岗位
     */
    private List<Option> jobs = new ArrayList<>();

    @Data
    public static class Option implements Serializable {

        /**
         * 唯一标识
         */
        private String key;

        /**
         * 展示名
         */
        private String label;

        /**
         * 兼容项标记
         */
        private boolean deprecated;

        private static final long serialVersionUID = 1L;
    }

    private static final long serialVersionUID = 1L;
}

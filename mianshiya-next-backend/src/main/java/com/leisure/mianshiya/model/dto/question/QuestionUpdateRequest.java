package com.leisure.mianshiya.model.dto.question;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 更新题目请求
 *
 *
 */
@Data
public class QuestionUpdateRequest implements Serializable {

    /**
     * id
     */
    private Long id;

    /**
     * 标题
     */
    private String title;

    /**
     * 内容
     */
    private String content;

    /**
     * 标签列表
     */
    private List<String> tags;

    /**
     * 推荐答案
     */
    private String answer;

    /**
     * 优先级（0-未设置；1-简单；2-中等；3-困难）
     */
    private Integer priority;

    /**
     * 答案解析
     */
    private String answerAnalysis;

    private static final long serialVersionUID = 1L;
}
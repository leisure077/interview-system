package com.leisure.mianshiya.model.dto.userQuestionPractice;

import lombok.Data;

import java.io.Serializable;

/**
 * 记录练习请求
 */
@Data
public class UserQuestionPracticeRecordRequest implements Serializable {

    /**
     * 题目 id
     */
    private Long questionId;

    /**
     * 状态（0-未开始；1-进行中；2-已完成）
     */
    private Integer status;

    /**
     * 掌握程度（0-未设置；1-不熟悉；2-熟悉；3-掌握）
     */
    private Integer masteryLevel;

    /**
     * 花费时间（秒，增量累加）
     */
    private Integer timeSpent;

    private static final long serialVersionUID = 1L;
}

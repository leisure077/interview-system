package com.leisure.mianshiya.model.dto.userQuestionPractice;

import com.leisure.mianshiya.common.PageRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;

/**
 * 查询练习记录请求
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class UserQuestionPracticeQueryRequest extends PageRequest implements Serializable {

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
     * 用户 id（由后端从登录态填充）
     */
    private Long userId;

    private static final long serialVersionUID = 1L;
}

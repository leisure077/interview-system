package com.leisure.mianshiya.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 用户题目练习记录
 * @TableName user_question_practice
 */
@TableName(value ="user_question_practice")
@Data
public class UserQuestionPractice implements Serializable {
    /**
     * id
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 用户 id
     */
    private Long userId;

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
     * 花费时间（秒）
     */
    private Integer timeSpent;

    /**
     * 提交次数
     */
    private Integer submitCount;

    /**
     * 最近练习时间
     */
    private Date lastPracticeTime;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}

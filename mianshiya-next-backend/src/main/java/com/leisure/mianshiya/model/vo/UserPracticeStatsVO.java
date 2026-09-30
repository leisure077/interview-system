package com.leisure.mianshiya.model.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 用户刷题统计视图
 */
@Data
public class UserPracticeStatsVO implements Serializable {

    /**
     * 已练习题目数
     */
    private Integer practicedCount;

    /**
     * 已完成题目数
     */
    private Integer completedCount;

    /**
     * 已掌握题目数
     */
    private Integer masteredCount;

    /**
     * 总用时（秒）
     */
    private Integer totalTimeSpent;

    private static final long serialVersionUID = 1L;
}

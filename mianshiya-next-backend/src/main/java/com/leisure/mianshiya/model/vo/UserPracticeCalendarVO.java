package com.leisure.mianshiya.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 用户年度刷题日历视图
 */
@Data
public class UserPracticeCalendarVO implements Serializable {

    /**
     * 年份
     */
    private Integer year;

    /**
     * 有刷题记录的日期（一年中的第几天，从 1 开始）
     */
    private List<Integer> days;

    /**
     * 当前连续刷题天数（仅统计年份为当年时有效，否则为 0）
     */
    private Integer currentStreak;

    /**
     * 该年度最长连续刷题天数
     */
    private Integer longestStreak;

    private static final long serialVersionUID = 1L;
}

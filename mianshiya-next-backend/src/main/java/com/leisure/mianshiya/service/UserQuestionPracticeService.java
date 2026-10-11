package com.leisure.mianshiya.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.IService;
import com.leisure.mianshiya.model.dto.userQuestionPractice.UserQuestionPracticeQueryRequest;
import com.leisure.mianshiya.model.dto.userQuestionPractice.UserQuestionPracticeRecordRequest;
import com.leisure.mianshiya.model.entity.UserQuestionPractice;
import com.leisure.mianshiya.model.vo.UserPracticeCalendarVO;
import com.leisure.mianshiya.model.vo.UserPracticeStatsVO;
import com.leisure.mianshiya.model.vo.UserQuestionPracticeVO;

/**
 * 用户题目练习记录服务
 */
public interface UserQuestionPracticeService extends IService<UserQuestionPractice> {

    /**
     * 记录或更新练习（upsert）
     */
    void recordPractice(UserQuestionPracticeRecordRequest request, long userId);

    /**
     * 获取用户刷题统计
     */
    UserPracticeStatsVO getUserPracticeStats(long userId);

    /**
     * 获取查询条件
     */
    QueryWrapper<UserQuestionPractice> getQueryWrapper(UserQuestionPracticeQueryRequest queryRequest);

    /**
     * 获取某道题的练习状态
     */
    UserQuestionPracticeVO getPracticeStatus(long userId, long questionId);

    /**
     * 打卡：在年度 BitMap 上标记今天刷过题
     */
    void markPracticeDay(long userId);

    /**
     * 获取年度刷题日历
     *
     * @param userId 用户 id
     * @param year   年份（为空表示当前年份）
     */
    UserPracticeCalendarVO getPracticeCalendar(long userId, Integer year);
}

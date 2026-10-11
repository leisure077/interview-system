package com.leisure.mianshiya.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.constant.CommonConstant;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.mapper.UserQuestionPracticeMapper;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.model.dto.userQuestionPractice.UserQuestionPracticeQueryRequest;
import com.leisure.mianshiya.model.dto.userQuestionPractice.UserQuestionPracticeRecordRequest;
import com.leisure.mianshiya.model.entity.UserQuestionPractice;
import com.leisure.mianshiya.model.vo.UserPracticeCalendarVO;
import com.leisure.mianshiya.model.vo.UserPracticeStatsVO;
import com.leisure.mianshiya.model.vo.UserQuestionPracticeVO;
import com.leisure.mianshiya.service.UserQuestionPracticeService;
import com.leisure.mianshiya.utils.SqlUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.redisson.api.RBitSet;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDate;
import java.util.BitSet;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.stream.Collectors;

/**
 * 用户题目练习记录服务实现
 */
@Service
@Slf4j
public class UserQuestionPracticeServiceImpl extends ServiceImpl<UserQuestionPracticeMapper, UserQuestionPractice>
        implements UserQuestionPracticeService {

    @Resource
    private RedissonClient redissonClient;

    @Override
    public void recordPractice(UserQuestionPracticeRecordRequest request, long userId) {
        Long questionId = request.getQuestionId();
        ThrowUtils.throwIf(questionId == null || questionId <= 0, ErrorCode.PARAMS_ERROR);

        LambdaQueryWrapper<UserQuestionPractice> wrapper = Wrappers.lambdaQuery(UserQuestionPractice.class)
                .eq(UserQuestionPractice::getUserId, userId)
                .eq(UserQuestionPractice::getQuestionId, questionId);
        UserQuestionPractice existing = this.getOne(wrapper);

        if (existing != null) {
            if (request.getStatus() != null) {
                existing.setStatus(request.getStatus());
            }
            if (request.getMasteryLevel() != null) {
                existing.setMasteryLevel(request.getMasteryLevel());
            }
            if (request.getTimeSpent() != null) {
                existing.setTimeSpent(existing.getTimeSpent() + request.getTimeSpent());
            }
            existing.setSubmitCount(existing.getSubmitCount() + 1);
            existing.setLastPracticeTime(new Date());
            boolean result = this.updateById(existing);
            ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        } else {
            UserQuestionPractice practice = new UserQuestionPractice();
            practice.setUserId(userId);
            practice.setQuestionId(questionId);
            practice.setStatus(request.getStatus() != null ? request.getStatus() : 1);
            practice.setMasteryLevel(request.getMasteryLevel() != null ? request.getMasteryLevel() : 0);
            practice.setTimeSpent(request.getTimeSpent() != null ? request.getTimeSpent() : 0);
            practice.setSubmitCount(1);
            practice.setLastPracticeTime(new Date());
            boolean result = this.save(practice);
            ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        }
        // 练习落库成功后才打卡，避免写库失败却在日历上留下记录
        markPracticeDay(userId);
    }

    @Override
    public UserPracticeStatsVO getUserPracticeStats(long userId) {
        UserPracticeStatsVO stats = new UserPracticeStatsVO();

        stats.setPracticedCount((int) this.count(Wrappers.lambdaQuery(UserQuestionPractice.class)
                .eq(UserQuestionPractice::getUserId, userId)));
        stats.setCompletedCount((int) this.count(Wrappers.lambdaQuery(UserQuestionPractice.class)
                .eq(UserQuestionPractice::getUserId, userId)
                .eq(UserQuestionPractice::getStatus, 2)));
        stats.setMasteredCount((int) this.count(Wrappers.lambdaQuery(UserQuestionPractice.class)
                .eq(UserQuestionPractice::getUserId, userId)
                .eq(UserQuestionPractice::getMasteryLevel, 3)));

        List<UserQuestionPractice> records = this.list(Wrappers.lambdaQuery(UserQuestionPractice.class)
                .select(UserQuestionPractice::getTimeSpent)
                .eq(UserQuestionPractice::getUserId, userId));
        int totalTime = records.stream()
                .mapToInt(r -> r.getTimeSpent() != null ? r.getTimeSpent() : 0)
                .sum();
        stats.setTotalTimeSpent(totalTime);

        return stats;
    }

    @Override
    public QueryWrapper<UserQuestionPractice> getQueryWrapper(UserQuestionPracticeQueryRequest queryRequest) {
        QueryWrapper<UserQuestionPractice> queryWrapper = new QueryWrapper<>();
        if (queryRequest == null) {
            return queryWrapper;
        }
        Long questionId = queryRequest.getQuestionId();
        Integer status = queryRequest.getStatus();
        Integer masteryLevel = queryRequest.getMasteryLevel();
        Long userId = queryRequest.getUserId();
        String sortField = queryRequest.getSortField();
        String sortOrder = queryRequest.getSortOrder();

        queryWrapper.eq(ObjectUtils.isNotEmpty(questionId), "questionId", questionId);
        queryWrapper.eq(ObjectUtils.isNotEmpty(status), "status", status);
        queryWrapper.eq(ObjectUtils.isNotEmpty(masteryLevel), "masteryLevel", masteryLevel);
        queryWrapper.eq(ObjectUtils.isNotEmpty(userId), "userId", userId);
        queryWrapper.orderBy(SqlUtils.validSortField(sortField),
                sortOrder.equals(CommonConstant.SORT_ORDER_ASC), sortField);
        return queryWrapper;
    }

    @Override
    public UserQuestionPracticeVO getPracticeStatus(long userId, long questionId) {
        LambdaQueryWrapper<UserQuestionPractice> wrapper = Wrappers.lambdaQuery(UserQuestionPractice.class)
                .eq(UserQuestionPractice::getUserId, userId)
                .eq(UserQuestionPractice::getQuestionId, questionId);
        UserQuestionPractice practice = this.getOne(wrapper);
        return UserQuestionPracticeVO.objToVo(practice);
    }

    @Override
    public void markPracticeDay(long userId) {
        LocalDate today = LocalDate.now();
        RBitSet bitSet = getPracticeBitSet(today.getYear(), userId);
        bitSet.set(today.getDayOfYear() - 1, true);
    }

    @Override
    public UserPracticeCalendarVO getPracticeCalendar(long userId, Integer year) {
        LocalDate today = LocalDate.now();
        int targetYear = year == null ? today.getYear() : year;
        // 一次性载入内存，避免逐位查询产生多次 Redis 请求
        BitSet practiceDays = getPracticeBitSet(targetYear, userId).asBitSet();

        List<Integer> days = new ArrayList<>();
        for (int index = practiceDays.nextSetBit(0); index >= 0; index = practiceDays.nextSetBit(index + 1)) {
            days.add(index + 1);
        }

        UserPracticeCalendarVO calendarVO = new UserPracticeCalendarVO();
        calendarVO.setYear(targetYear);
        calendarVO.setDays(days);
        calendarVO.setLongestStreak(calcLongestStreak(practiceDays));
        calendarVO.setCurrentStreak(targetYear == today.getYear() ? calcCurrentStreak(practiceDays, today) : 0);
        return calendarVO;
    }

    private RBitSet getPracticeBitSet(int year, long userId) {
        return redissonClient.getBitSet(RedisConstant.getUserPracticeCalendarKey(year, userId));
    }

    /**
     * 最长连续刷题天数。BitMap 上相邻的位就是相邻的日期，位不连续即为断卡。
     */
    private int calcLongestStreak(BitSet days) {
        int longest = 0;
        int running = 0;
        int previous = -2;
        for (int index = days.nextSetBit(0); index >= 0; index = days.nextSetBit(index + 1)) {
            running = index == previous + 1 ? running + 1 : 1;
            previous = index;
            longest = Math.max(longest, running);
        }
        return longest;
    }

    /**
     * 当前连续刷题天数。今天还没刷不算断卡，从昨天起回溯。
     */
    private int calcCurrentStreak(BitSet days, LocalDate today) {
        int index = days.get(today.getDayOfYear() - 1)
                ? today.getDayOfYear() - 1
                : today.getDayOfYear() - 2;
        int streak = 0;
        while (index >= 0 && days.get(index)) {
            streak++;
            index--;
        }
        return streak;
    }
}

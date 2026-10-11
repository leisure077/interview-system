package com.leisure.mianshiya.constant;

/**
 * Redis 常量
 */
public interface RedisConstant {

    /**
     * 用户刷题打卡日历的 Redis key 前缀（按年切分，值为 BitMap）
     */
    String USER_PRACTICE_CALENDAR_REDIS_KEY_PREFIX = "user:practice_calendar";

    /**
     * 获取用户刷题打卡日历的 Redis Key
     * @param year 年份
     * @param userId 用户 id
     * @return 拼接好的 Redis Key
     */
    static String getUserPracticeCalendarKey(int year, long userId) {
        return String.format("%s:%s:%s", USER_PRACTICE_CALENDAR_REDIS_KEY_PREFIX, year, userId);
    }

    /**
     * 题目详情缓存的 Redis key 前缀
     */
    String QUESTION_DETAIL_REDIS_KEY_PREFIX = "question:detail";

    /**
     * 获取题目详情缓存的 Redis Key
     * @param questionId 题目 id
     * @return 拼接好的 Redis Key
     */
    static String getQuestionDetailRedisKey(long questionId) {
        return String.format("%s:%s", QUESTION_DETAIL_REDIS_KEY_PREFIX, questionId);
    }
}

package com.leisure.mianshiya.service;

import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.model.vo.UserPracticeCalendarVO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBitSet;
import org.redisson.api.RedissonClient;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;
import java.time.LocalDate;

/**
 * 刷题打卡日历行为测试（BitMap 幂等 + 连续天数统计）
 */
@SpringBootTest
public class UserPracticeCalendarTest {

    /**
     * 测试专用用户 id，避免污染真实数据
     */
    private static final long TEST_USER_ID = 990000001L;

    @Resource
    private UserQuestionPracticeService userQuestionPracticeService;

    @Resource
    private RedissonClient redissonClient;

    @Test
    void practiceCalendarShouldStayIdempotentAndCountStreak() {
        LocalDate today = LocalDate.now();
        int year = today.getYear();
        RBitSet bitSet = redissonClient.getBitSet(RedisConstant.getUserPracticeCalendarKey(year, TEST_USER_ID));
        bitSet.clear();

        // 同一天重复打卡只占一位
        userQuestionPracticeService.markPracticeDay(TEST_USER_ID);
        userQuestionPracticeService.markPracticeDay(TEST_USER_ID);

        // 再补上前两天，构成连续 3 天
        bitSet.set(today.minusDays(1).getDayOfYear() - 1);
        bitSet.set(today.minusDays(2).getDayOfYear() - 1);

        UserPracticeCalendarVO calendar = userQuestionPracticeService.getPracticeCalendar(TEST_USER_ID, year);
        Assertions.assertEquals(3, calendar.getDays().size());
        Assertions.assertEquals(today.getDayOfYear(), calendar.getDays().get(2).intValue());
        Assertions.assertEquals(3, calendar.getCurrentStreak().intValue());
        Assertions.assertEquals(3, calendar.getLongestStreak().intValue());

        // 跨年 key 互不影响
        Assertions.assertTrue(userQuestionPracticeService.getPracticeCalendar(TEST_USER_ID, year - 1).getDays().isEmpty());

        bitSet.clear();
    }
}

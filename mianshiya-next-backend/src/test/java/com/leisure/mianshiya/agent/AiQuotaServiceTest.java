package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.AiProperties;
import org.junit.jupiter.api.Test;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 日配额：先自增占位再判断，超限回滚，保证并发下不会超额放行。
 */
class AiQuotaServiceTest {

    @Test
    void consumeWithinLimitShouldSucceed() {
        RedissonClient redisson = mock(RedissonClient.class);
        RAtomicLong counter = mock(RAtomicLong.class);
        when(redisson.getAtomicLong(anyString())).thenReturn(counter);
        when(counter.incrementAndGet()).thenReturn(1L, 2L);
        when(counter.remainTimeToLive()).thenReturn(-1L);

        AiQuotaService service = service(redisson, 2, 1000);

        assertTrue(service.tryConsumeTurn(1L));
        assertTrue(service.tryConsumeTurn(1L));
        verify(counter, never()).decrementAndGet();
        verify(counter, org.mockito.Mockito.atLeastOnce()).expire(anyLong(), eq(TimeUnit.SECONDS));
    }

    @Test
    void exceedLimitShouldRollback() {
        RedissonClient redisson = mock(RedissonClient.class);
        RAtomicLong counter = mock(RAtomicLong.class);
        when(redisson.getAtomicLong(anyString())).thenReturn(counter);
        when(counter.incrementAndGet()).thenReturn(3L);
        when(counter.remainTimeToLive()).thenReturn(1000L);

        AiQuotaService service = service(redisson, 2, 1000);

        assertFalse(service.tryConsumeTurn(1L), "第 3 次应超限");
        verify(counter).decrementAndGet();
        // TTL 已存在时不重复设置
        verify(counter, never()).expire(anyLong(), eq(TimeUnit.SECONDS));
    }

    @Test
    void nonPositiveLimitShouldDisableQuota() {
        RedissonClient redisson = mock(RedissonClient.class);
        AiQuotaService service = service(redisson, 0, 1000);

        assertTrue(service.tryConsumeTurn(1L));
        verify(redisson, never()).getAtomicLong(anyString());
    }

    @Test
    void addTokensShouldIgnoreNonPositiveValue() {
        RedissonClient redisson = mock(RedissonClient.class);
        AiQuotaService service = service(redisson, 10, 1000);

        service.addTokens(1L, 0);

        verify(redisson, never()).getAtomicLong(anyString());
    }

    @Test
    void addTokensShouldAccumulateAndExpire() {
        RedissonClient redisson = mock(RedissonClient.class);
        RAtomicLong counter = mock(RAtomicLong.class);
        when(redisson.getAtomicLong(contains(":tokens"))).thenReturn(counter);
        when(counter.remainTimeToLive()).thenReturn(-1L);

        AiQuotaService service = service(redisson, 10, 1000);

        service.addTokens(1L, 300L);

        verify(counter).addAndGet(300L);
        verify(counter).expire(anyLong(), eq(TimeUnit.SECONDS));
    }

    @Test
    void statusShouldComputeRemaining() {
        RedissonClient redisson = mock(RedissonClient.class);
        RAtomicLong turns = mock(RAtomicLong.class);
        RAtomicLong tokens = mock(RAtomicLong.class);
        when(redisson.getAtomicLong(contains(":turns"))).thenReturn(turns);
        when(redisson.getAtomicLong(contains(":tokens"))).thenReturn(tokens);
        when(turns.get()).thenReturn(4L);
        when(tokens.get()).thenReturn(1500L);

        AiQuotaService service = service(redisson, 10, 2000);

        AiQuotaService.QuotaStatus status = service.getStatus(1L);

        assertEquals(10, status.getDailyTurns());
        assertEquals(4, status.getUsedTurns());
        assertEquals(6, status.getRemainingTurns());
        assertEquals(2000, status.getDailyTokens());
        assertEquals(1500, status.getUsedTokens());
        assertEquals(500, status.getRemainingTokens());
    }

    private AiQuotaService service(RedissonClient redisson, int dailyTurns, long dailyTokens) {
        AiProperties properties = new AiProperties();
        properties.getQuota().setDailyTurns(dailyTurns);
        properties.getQuota().setDailyTokens(dailyTokens);
        AiQuotaService service = new AiQuotaService();
        ReflectionTestUtils.setField(service, "redissonClient", redisson);
        ReflectionTestUtils.setField(service, "aiProperties", properties);
        return service;
    }
}

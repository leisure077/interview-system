package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.constant.RedisConstant;
import lombok.Data;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;

/**
 * 用户日配额：按「用户 + 日期」在 Redis 计数，TTL 到次日零点自动清空。
 * <p>
 * 轮次用原子自增先占位再判断，超限回滚，避免并发下超额放行；
 * token 在每轮结束后累加（生成完才知道真实用量），只用于提示与后续限流。
 */
@Service
public class AiQuotaService {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private AiProperties aiProperties;

    /**
     * 占用一次对话轮次；额度不足返回 false（已回滚计数）
     */
    public boolean tryConsumeTurn(long userId) {
        long limit = aiProperties.getQuota().getDailyTurns();
        if (limit <= 0) {
            return true;
        }
        RAtomicLong turns = counter(userId, "turns");
        long used = turns.incrementAndGet();
        expireAtNextMidnight(turns);
        if (used > limit) {
            turns.decrementAndGet();
            return false;
        }
        return true;
    }

    public void addTokens(long userId, long tokens) {
        if (tokens <= 0) {
            return;
        }
        RAtomicLong counter = counter(userId, "tokens");
        counter.addAndGet(tokens);
        expireAtNextMidnight(counter);
    }

    public QuotaStatus getStatus(long userId) {
        AiProperties.Quota quota = aiProperties.getQuota();
        long usedTurns = read(userId, "turns");
        long usedTokens = read(userId, "tokens");
        QuotaStatus status = new QuotaStatus();
        status.setDailyTurns(quota.getDailyTurns());
        status.setUsedTurns(usedTurns);
        status.setRemainingTurns(Math.max(0, quota.getDailyTurns() - usedTurns));
        status.setDailyTokens(quota.getDailyTokens());
        status.setUsedTokens(usedTokens);
        status.setRemainingTokens(Math.max(0, quota.getDailyTokens() - usedTokens));
        return status;
    }

    private long read(long userId, String field) {
        return counter(userId, field).get();
    }

    private RAtomicLong counter(long userId, String field) {
        return redissonClient.getAtomicLong(
                RedisConstant.getAiQuotaKey(userId, LocalDate.now().format(DATE_FORMATTER)) + ":" + field);
    }

    private void expireAtNextMidnight(RAtomicLong counter) {
        if (counter.remainTimeToLive() > 0) {
            return;
        }
        LocalDateTime nextMidnight = LocalDate.now().plusDays(1).atStartOfDay();
        long seconds = java.time.Duration.between(LocalDateTime.now(), nextMidnight).getSeconds();
        counter.expire(Math.max(60, seconds), TimeUnit.SECONDS);
    }

    @Data
    public static class QuotaStatus {

        private int dailyTurns;

        private long usedTurns;

        private long remainingTurns;

        private long dailyTokens;

        private long usedTokens;

        private long remainingTokens;
    }
}

package com.leisure.mianshiya.cache;

import lombok.Data;

/**
 * 多级缓存命中情况快照，用于验证缓存真的生效、以及压测时看命中率
 */
@Data
public class MultiLevelCacheStats {

    /**
     * 命中本地缓存次数
     */
    private long l1Hit;

    /**
     * 命中 Redis 次数
     */
    private long l2Hit;

    /**
     * 命中空值占位次数（穿透被挡掉的次数）
     */
    private long nullHit;

    /**
     * 真正回源查库次数
     */
    private long loaded;

    /**
     * 没抢到回源锁、走等待重试的次数（击穿被挡掉的次数）
     */
    private long lockSkipped;

    /**
     * 当前本地缓存里的条目数
     */
    private long l1EntryCount;

    /**
     * 当前被判为热点的 key 数
     */
    private long hotKeyCount;

    /**
     * 读请求总数
     */
    public long getTotalReads() {
        return l1Hit + l2Hit + nullHit + loaded + lockSkipped;
    }

    /**
     * 缓存命中率（本地 + Redis + 空值占位都算命中）
     */
    public double getHitRate() {
        long total = getTotalReads();
        return total == 0 ? 0d : (double) (l1Hit + l2Hit + nullHit) / total;
    }
}

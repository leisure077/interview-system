package com.leisure.mianshiya.cache;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 多级缓存参数，前缀 cache.multi-level
 */
@Data
@Component
@ConfigurationProperties(prefix = "cache.multi-level")
public class MultiLevelCacheProperties {

    /**
     * 本地缓存最多容纳的条目数
     */
    private int l1MaxSize = 2048;

    /**
     * 本地缓存写入后过期秒数。刻意取短，把多实例间的脏读窗口压到秒级
     */
    private long l1TtlSeconds = 10;

    /**
     * 判定为热 key 的访问次数阈值
     */
    private int hotThreshold = 20;

    /**
     * 热点统计窗口秒数，窗口内累计达到阈值才升级为本地缓存
     */
    private long hotWindowSeconds = 10;

    /**
     * 空值占位在 Redis 中的存活秒数，用于挡住对同一不存在 id 的重复回源
     */
    private long nullTtlSeconds = 60;

    /**
     * Redis 过期时间的随机抖动上限秒数，避免同批 key 同时失效造成雪崩
     */
    private long ttlJitterSeconds = 300;

    /**
     * 回源互斥锁的自动释放时间，进程崩溃时靠它兜底
     */
    private long lockLeaseSeconds = 30;

    /**
     * 没抢到锁时最多重试读取 L2 的次数（每次间隔 50ms）。
     * <p>
     * 至少要覆盖一次正常回源耗时，否则等不到结果的线程会各自查库，击穿保护形同虚设；
     * 但也不能无限等，持锁线程崩溃时总得让请求走下去。
     */
    private int lockRetryTimes = 40;
}

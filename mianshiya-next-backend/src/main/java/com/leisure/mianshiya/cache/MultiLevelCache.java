package com.leisure.mianshiya.cache;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.leisure.mianshiya.constant.RedisConstant;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

/**
 * 两级缓存：Caffeine 本地缓存（L1，只放热点）+ Redis（L2，全量）。
 * <p>
 * 一次读请求的路径：L1 -> L2 -> 抢到互斥锁的线程回源，其余线程等一会儿再读 L2。
 * 空值会以占位形式缓存，避免不存在的 id 每次都打到数据库；Redis 的过期时间带随机抖动，
 * 避免同一批 key 同时失效；数据变更时删除 L2 并通过 Redis 发布订阅通知所有实例清掉 L1。
 */
@Slf4j
@Component
public class MultiLevelCache {

    /**
     * L2 中的空值占位，不是合法 JSON 的开头，读到它就说明这个 key 确认不存在
     */
    private static final String NULL_MARKER = "__NULL__";

    /**
     * L1 中的空值占位。Caffeine 不允许缓存 null，用单例对象表达
     */
    private static final Object NULL_VALUE = new Object();

    /**
     * 没抢到锁时的重试间隔，够让持锁线程完成一次查库 + 写缓存
     */
    private static final long LOCK_RETRY_SLEEP_MILLIS = 50L;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private MultiLevelCacheProperties properties;

    /**
     * 不复用 Spring 的 ObjectMapper：缓存要能容忍视图对象里的只读派生字段
     * （比如 MyBatis-Plus Page 的 pages），反序列化时直接忽略而不是报错
     */
    private final ObjectMapper objectMapper = new ObjectMapper()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private Cache<String, Object> l1Cache;

    private Cache<String, AtomicInteger> accessCounter;

    private Cache<String, Boolean> hotKeys;

    private RTopic evictTopic;

    /**
     * 热点 key 提升广播频道：本实例首次判热后 publish，其它实例订阅后从 L2 预热到自己的 L1
     */
    private RTopic hotPromoteTopic;

    /**
     * 记录本实例已经广播过的热点 key（同窗口内只发一次 publish，避免广播风暴）
     */
    private Cache<String, Boolean> broadcastedHotKeys;

    private final LongAdder l1Hit = new LongAdder();
    private final LongAdder l2Hit = new LongAdder();
    private final LongAdder nullHit = new LongAdder();
    private final LongAdder loaded = new LongAdder();
    private final LongAdder lockSkipped = new LongAdder();

    @PostConstruct
    public void init() {
        l1Cache = Caffeine.newBuilder()
                .maximumSize(properties.getL1MaxSize())
                .expireAfterWrite(Duration.ofSeconds(properties.getL1TtlSeconds()))
                .build();
        accessCounter = Caffeine.newBuilder()
                .maximumSize(properties.getL1MaxSize())
                .expireAfterWrite(Duration.ofSeconds(properties.getHotWindowSeconds()))
                .build();
        // 热点身份比统计窗口活得更久，否则刚被判热就掉出本地缓存
        hotKeys = Caffeine.newBuilder()
                .maximumSize(properties.getL1MaxSize())
                .expireAfterWrite(Duration.ofSeconds(properties.getHotWindowSeconds() * 6))
                .build();
        evictTopic = redissonClient.getTopic(RedisConstant.CACHE_L1_EVICT_TOPIC, StringCodec.INSTANCE);
        evictTopic.addListener(String.class, (channel, key) -> l1Cache.invalidate(key));

        // === 跨实例热点协同 ===
        // 本实例 publish 热点 key，其它实例订阅后从 L2 预热到自己的 L1
        hotPromoteTopic = redissonClient.getTopic(RedisConstant.CACHE_L1_HOT_PROMOTE_TOPIC, StringCodec.INSTANCE);
        hotPromoteTopic.addListener(String.class, (channel, key) -> {
            String json = l2Bucket(key).get();
            if (json != null && !NULL_MARKER.equals(json)) {
                l1Cache.put(key, json);
                log.debug("[HotPromote] 本地预热 key={}", key);
            }
        });
        broadcastedHotKeys = Caffeine.newBuilder()
                .maximumSize(properties.getL1MaxSize())
                .expireAfterWrite(Duration.ofSeconds(properties.getHotWindowSeconds()))
                .build();
    }

    /**
     * 读缓存，未命中时用 loader 回源
     *
     * @param key        缓存 key，同时作为本地缓存的 key
     * @param type       值的类型
     * @param ttlSeconds L2 基础过期秒数，实际过期时间会再加随机抖动
     * @param loader     回源逻辑，返回 null 表示数据不存在
     */
    public <T> T get(String key, Class<T> type, long ttlSeconds, Supplier<T> loader) {
        Object localValue = l1Cache.getIfPresent(key);
        if (localValue == NULL_VALUE) {
            nullHit.increment();
            return null;
        }
        if (localValue != null) {
            l1Hit.increment();
            // 跨实例热点协同时，Pub/Sub 监听器从 L2 读的是 JSON 字符串塞到了 L1。
            // 这里兼容两种形态：强类型对象（正常写入）或 JSON 字符串（跨实例预热写入）
            if (localValue instanceof String) {
                T deserialized = deserialize(key, (String) localValue, type);
                if (deserialized != null) {
                    // 反序列化成功后把强类型对象替换回来，后续访问就走正路了
                    l1Cache.put(key, deserialized);
                }
                return deserialized;
            }
            return type.cast(localValue);
        }
        markAccess(key);
        L2Read<T> cached = readL2(key, type);
        if (cached.isHit()) {
            return finishFromL2(key, cached);
        }
        return loadWithLock(key, type, ttlSeconds, loader);
    }

    /**
     * 删除缓存并通知其它实例清掉本地缓存。数据变更后必须调用，否则只能等 L2 过期。
     */
    public void evict(String key) {
        l2Bucket(key).delete();
        l1Cache.invalidate(key);
        evictTopic.publish(key);
    }

    /**
     * 直读 L2 的值，不回源、不记账、也不升级本地缓存。
     * <p>
     * 给对账这类「要看缓存里当前到底存了什么」的批处理用；
     * 缓存里是空值占位或者已过期时返回 null。
     */
    public <T> T peek(String key, Class<T> type) {
        L2Read<T> read = readL2(key, type);
        return read.isNullValue() ? null : read.getValue();
    }

    public MultiLevelCacheStats getStats() {
        MultiLevelCacheStats stats = new MultiLevelCacheStats();
        stats.setL1Hit(l1Hit.sum());
        stats.setL2Hit(l2Hit.sum());
        stats.setNullHit(nullHit.sum());
        stats.setLoaded(loaded.sum());
        stats.setLockSkipped(lockSkipped.sum());
        stats.setL1EntryCount(l1Cache.estimatedSize());
        stats.setHotKeyCount(hotKeys.estimatedSize());
        return stats;
    }

    /**
     * 只统计本进程内的访问频次来判热。
     * <p>
     * 没有用京东 hotkey：它要额外部署 etcd + worker 两个组件才能把判定结果推给客户端，
     * 代价远大于单机判定省下的那点精度。多实例之间通过 Redis Pub/Sub 广播热点 key，
     * 其它实例据此从 L2 预热到本地 L1，形成跨实例热点协同。
     * 这比部署重型 Worker 集群 + Etcd 的方案 ROI 高得多，对当前业务体量（面试题平台 QPS 千级以内）够用。
     */
    private void markAccess(String key) {
        AtomicInteger counter = accessCounter.get(key, k -> new AtomicInteger());
        if (counter.incrementAndGet() >= properties.getHotThreshold()) {
            hotKeys.put(key, Boolean.TRUE);
            // 首次判热时广播，同窗口内同一 key 只发一次（broadcastedHotKeys 去重）
            if (broadcastedHotKeys.getIfPresent(key) == null) {
                broadcastedHotKeys.put(key, Boolean.TRUE);
                hotPromoteTopic.publish(key);
                log.debug("[HotPromote] 判热广播 key={}", key);
            }
        }
    }

    private boolean isHot(String key) {
        return Boolean.TRUE.equals(hotKeys.getIfPresent(key));
    }

    private void promoteToLocal(String key, Object value) {
        if (isHot(key)) {
            l1Cache.put(key, value);
        }
    }

    private <T> T loadWithLock(String key, Class<T> type, long ttlSeconds, Supplier<T> loader) {
        RLock lock = redissonClient.getLock(lockKey(key));
        boolean acquired = false;
        try {
            acquired = lock.tryLock(0, properties.getLockLeaseSeconds(), TimeUnit.SECONDS);
            if (!acquired) {
                // 已有线程在回源。等它把结果写进 L2；等不到再自己查一次（不写缓存），
                // 因为持锁线程可能已经崩溃，不能让请求无限等下去。
                lockSkipped.increment();
                L2Read<T> waited = waitForL2(key, type);
                if (waited.isHit()) {
                    return finishFromL2(key, waited);
                }
                return loader.get();
            }
            // 拿到锁之前可能已被别的请求写好，复查一次再回源
            L2Read<T> existing = readL2(key, type);
            if (existing.isHit()) {
                return finishFromL2(key, existing);
            }
            T value = loader.get();
            loaded.increment();
            if (value == null) {
                l2Bucket(key).set(NULL_MARKER, properties.getNullTtlSeconds(), TimeUnit.SECONDS);
                promoteToLocal(key, NULL_VALUE);
                return null;
            }
            l2Bucket(key).set(serialize(key, value), ttlWithJitter(ttlSeconds), TimeUnit.SECONDS);
            promoteToLocal(key, value);
            return value;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return loader.get();
        } finally {
            if (acquired && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 命中 L2 后统一记账并决定是否升级到本地缓存
     */
    private <T> T finishFromL2(String key, L2Read<T> read) {
        if (read.isNullValue()) {
            nullHit.increment();
            promoteToLocal(key, NULL_VALUE);
            return null;
        }
        l2Hit.increment();
        promoteToLocal(key, read.getValue());
        return read.getValue();
    }

    private <T> L2Read<T> readL2(String key, Class<T> type) {
        String cachedJson = l2Bucket(key).get();
        if (cachedJson == null) {
            return L2Read.miss();
        }
        if (NULL_MARKER.equals(cachedJson)) {
            return L2Read.nullValue();
        }
        T value = deserialize(key, cachedJson, type);
        return value == null ? L2Read.miss() : L2Read.of(value);
    }

    private <T> L2Read<T> waitForL2(String key, Class<T> type) {
        for (int i = 0; i < properties.getLockRetryTimes(); i++) {
            sleepQuietly(LOCK_RETRY_SLEEP_MILLIS);
            L2Read<T> read = readL2(key, type);
            if (read.isHit()) {
                return read;
            }
        }
        return L2Read.miss();
    }

    /**
     * L2 的一次读取结果。要区分「没有这个 key」和「缓存着空值」，两者后续动作完全不同。
     */
    private static final class L2Read<T> {

        private final boolean hit;

        private final boolean nullValue;

        private final T value;

        private L2Read(boolean hit, boolean nullValue, T value) {
            this.hit = hit;
            this.nullValue = nullValue;
            this.value = value;
        }

        private static <T> L2Read<T> miss() {
            return new L2Read<>(false, false, null);
        }

        private static <T> L2Read<T> nullValue() {
            return new L2Read<>(true, true, null);
        }

        private static <T> L2Read<T> of(T value) {
            return new L2Read<>(true, false, value);
        }

        private boolean isHit() {
            return hit;
        }

        private boolean isNullValue() {
            return nullValue;
        }

        private T getValue() {
            return value;
        }
    }

    /**
     * 同一批 key 往往在同一秒被写入（比如全量预热），过期时间也就会在同一秒集体失效。
     * 加一点随机抖动把它们错开，避免雪崩时数据库被同一波请求打穿。
     */
    private long ttlWithJitter(long ttlSeconds) {
        long jitter = properties.getTtlJitterSeconds();
        return jitter <= 0 ? ttlSeconds : ttlSeconds + ThreadLocalRandom.current().nextLong(jitter);
    }

    private <T> String serialize(String key, T value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("缓存值序列化失败, key=" + key, e);
        }
    }

    private <T> T deserialize(String key, String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            // 结构变更（比如新加了不兼容字段）时不能让读请求整体失败，删掉脏缓存回源
            log.warn("缓存值反序列化失败，删除脏缓存并回源, key={}", key, e);
            evict(key);
            return null;
        }
    }

    private RBucket<String> l2Bucket(String key) {
        // 显式指定 StringCodec：L2 里存的就是纯 JSON 字符串，不带 Redisson 默认 codec 的类型头，
        // 用 redis-cli 或者别的语言的客户端都能直接读，也省掉那层二进制开销
        return redissonClient.getBucket(key, StringCodec.INSTANCE);
    }

    private String lockKey(String key) {
        return key + ":lock";
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

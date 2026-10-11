package com.leisure.mianshiya.cache;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.model.vo.QuestionBankVO;
import com.leisure.mianshiya.model.vo.QuestionVO;
import com.leisure.mianshiya.model.vo.UserVO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 多级缓存行为测试：热点升级、穿透、击穿、抖动、失效广播
 */
@SpringBootTest
public class MultiLevelCacheTest {

    private static final long TTL_SECONDS = 60L;

    @Resource
    private MultiLevelCache multiLevelCache;

    @Resource
    private MultiLevelCacheProperties properties;

    @Resource
    private RedissonClient redissonClient;

    /**
     * 视图对象里嵌着 MyBatis-Plus 的 Page，缓存必须能原样还原分页信息和嵌套列表，
     * 否则命中缓存反而会让前端拿到残缺数据
     */
    @Test
    void shouldRoundTripBankVoWithQuestionPage() {
        String key = RedisConstant.getBankDetailRedisKey(990000001L, 1L, true, 1L, 200L);
        multiLevelCache.evict(key);

        QuestionBankVO cached = multiLevelCache.get(key, QuestionBankVO.class, TTL_SECONDS, this::buildBankVO);
        Assertions.assertNotNull(cached);
        Assertions.assertEquals(37L, cached.getQuestionPage().getTotal());
        Assertions.assertEquals(200L, cached.getQuestionPage().getSize());
        Assertions.assertEquals(1, cached.getQuestionPage().getRecords().size());
        QuestionVO questionVO = cached.getQuestionPage().getRecords().get(0);
        Assertions.assertEquals("Java 基础", questionVO.getTitle());
        Assertions.assertEquals(2, questionVO.getPriority());
        // 嵌套的用户视图同样要还原成强类型，不能退化成 Map
        Assertions.assertEquals("出题人", questionVO.getUser().getUserName());

        multiLevelCache.evict(key);
    }

    /**
     * 不存在的 id 也要缓存（空值占位），否则每次请求都会打到数据库
     */
    @Test
    void shouldCacheNullToBlockPenetration() {
        String key = "test:cache:null:" + System.nanoTime();
        AtomicInteger loadCount = new AtomicInteger();

        Assertions.assertNull(multiLevelCache.get(key, QuestionBankVO.class, TTL_SECONDS, () -> {
            loadCount.incrementAndGet();
            return null;
        }));
        Assertions.assertNull(multiLevelCache.get(key, QuestionBankVO.class, TTL_SECONDS, () -> {
            loadCount.incrementAndGet();
            return null;
        }));

        Assertions.assertEquals(1, loadCount.get(), "空值没有被缓存，回源了两次");
        redissonClient.getBucket(key).delete();
    }

    /**
     * 冷 key 被并发打穿时，只允许一个线程回源，其余线程等它写完缓存
     */
    @Test
    void shouldRebuildWithSingleFlightOnConcurrentMiss() throws Exception {
        String key = "test:cache:击穿:" + System.nanoTime();
        int threadCount = 20;
        AtomicInteger loadCount = new AtomicInteger();
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    multiLevelCache.get(key, QuestionBankVO.class, TTL_SECONDS, () -> {
                        loadCount.incrementAndGet();
                        // 模拟一次慢查询，给并发线程留出抢锁的时间窗
                        sleepQuietly(300);
                        return buildBankVO();
                    });
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            });
        }
        startLatch.countDown();
        Assertions.assertTrue(doneLatch.await(30, TimeUnit.SECONDS), "并发回源卡死了");
        executor.shutdownNow();

        Assertions.assertEquals(1, loadCount.get(), "击穿保护失效，回源了 " + loadCount.get() + " 次");
        redissonClient.getBucket(key).delete();
    }

    /**
     * 只有窗口内被反复访问的 key 才升级到本地缓存，避免把不热的数据常驻堆内存
     */
    @Test
    void shouldPromoteHotKeyToLocalCache() {
        String key = "test:cache:hot:" + System.nanoTime();
        int originalThreshold = properties.getHotThreshold();
        properties.setHotThreshold(3);
        AtomicInteger loadCount = new AtomicInteger();
        long l1HitBefore = multiLevelCache.getStats().getL1Hit();

        try {
            // 前 3 次判热，第 4 次起应该走本地缓存
            for (int i = 0; i < 8; i++) {
                multiLevelCache.get(key, QuestionBankVO.class, TTL_SECONDS, () -> {
                    loadCount.incrementAndGet();
                    return buildBankVO();
                });
            }
        } finally {
            properties.setHotThreshold(originalThreshold);
        }

        Assertions.assertEquals(1, loadCount.get());
        Assertions.assertTrue(multiLevelCache.getStats().getL1Hit() > l1HitBefore, "热 key 没有进本地缓存");
        redissonClient.getBucket(key).delete();
    }

    /**
     * 过期时间要落在 [ttl, ttl + jitter) 区间内，让同批写入的 key 错开失效
     */
    @Test
    void shouldAddJitterToRemoteTtl() {
        String key = "test:cache:jitter:" + System.nanoTime();
        multiLevelCache.get(key, QuestionBankVO.class, TTL_SECONDS, this::buildBankVO);

        long remainMillis = redissonClient.getBucket(key).remainTimeToLive();
        long minMillis = TTL_SECONDS * 1000 - 1000;
        long maxMillis = (TTL_SECONDS + properties.getTtlJitterSeconds()) * 1000;
        Assertions.assertTrue(remainMillis >= minMillis && remainMillis <= maxMillis,
                "TTL 不在抖动区间 [" + minMillis + ", " + maxMillis + "] 内：" + remainMillis);
        redissonClient.getBucket(key).delete();
    }

    /**
     * 空值占位的 TTL 走独立配置，不能和正式数据一样长，否则新建的数据会被占位挡住
     */
    @Test
    void shouldUseShorterTtlForNullPlaceholder() {
        String key = "test:cache:nullTtl:" + System.nanoTime();
        multiLevelCache.get(key, QuestionBankVO.class, TTL_SECONDS, () -> null);

        RBucket<String> bucket = redissonClient.getBucket(key, StringCodec.INSTANCE);
        Assertions.assertEquals("__NULL__", bucket.get());
        long remainMillis = bucket.remainTimeToLive();
        Assertions.assertTrue(remainMillis <= properties.getNullTtlSeconds() * 1000,
                "空值占位用了正式 TTL：" + remainMillis);
        bucket.delete();
    }

    private QuestionBankVO buildBankVO() {
        QuestionBankVO bankVO = new QuestionBankVO();
        bankVO.setId(990000001L);
        bankVO.setTitle("Java 题库");

        QuestionVO questionVO = new QuestionVO();
        questionVO.setId(1L);
        questionVO.setTitle("Java 基础");
        questionVO.setPriority(2);
        UserVO userVO = new UserVO();
        userVO.setId(1L);
        userVO.setUserName("出题人");
        questionVO.setUser(userVO);

        Page<QuestionVO> questionPage = new Page<>(1, 200, 37);
        questionPage.setRecords(Collections.singletonList(questionVO));
        bankVO.setQuestionPage(questionPage);
        return bankVO;
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

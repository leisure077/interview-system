package com.leisure.mianshiya.job.cycle;

import com.leisure.mianshiya.esdao.QuestionEsDao;
import com.leisure.mianshiya.mapper.EsSyncWatermarkMapper;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.entity.EsSyncWatermark;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;

import javax.annotation.Resource;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 同步任务分布式锁测试
 */
@SpringBootTest
class IncSyncQuestionToEsTest {

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private EsSyncWatermarkMapper esSyncWatermarkMapper;

    @Resource
    private QuestionMapper questionMapper;

    private static final String JOB_NAME = "incSyncQuestionToEs";

    /**
     * ES 未启动，写入用 mock 占位；本测试只验证锁的抢占与释放
     */
    private IncSyncQuestionToEs buildJob() {
        IncSyncQuestionToEs job = new IncSyncQuestionToEs();
        ReflectionTestUtils.setField(job, "redissonClient", redissonClient);
        ReflectionTestUtils.setField(job, "esSyncWatermarkMapper", esSyncWatermarkMapper);
        ReflectionTestUtils.setField(job, "questionMapper", questionMapper);
        ReflectionTestUtils.setField(job, "questionEsDao", Mockito.mock(QuestionEsDao.class));
        return job;
    }

    @Test
    void skipWhenLockHeldByAnother() throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        // Redisson 属主是 客户端UUID:线程id，同线程再加锁会重入成功，必须换线程才等价于另一个实例
        Thread otherInstance = new Thread(() -> {
            RLock lock = redissonClient.getLock(IncSyncQuestionToEs.LOCK_KEY);
            try {
                if (lock.tryLock(0, 30, TimeUnit.SECONDS)) {
                    held.countDown();
                    release.await(30, TimeUnit.SECONDS);
                    lock.unlock();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        otherInstance.start();
        Assertions.assertTrue(held.await(5, TimeUnit.SECONDS), "另一线程未持有锁，测试无效");
        try {
            buildJob().run();
            // 抢不到锁：锁内逻辑一行都没执行，水位线记录都不该被初始化
            Assertions.assertNull(esSyncWatermarkMapper.selectById(JOB_NAME));
            Assertions.assertTrue(redissonClient.getLock(IncSyncQuestionToEs.LOCK_KEY).isLocked());
        } finally {
            release.countDown();
            otherInstance.join(10_000);
            esSyncWatermarkMapper.deleteById(JOB_NAME);
        }
    }

    @Test
    void acquireAdvanceAndRelease() {
        try {
            buildJob().run();
            EsSyncWatermark watermark = esSyncWatermarkMapper.selectById(JOB_NAME);
            Assertions.assertNotNull(watermark, "抢到锁后应初始化并推进水位线");
            Assertions.assertFalse(redissonClient.getLock(IncSyncQuestionToEs.LOCK_KEY).isLocked(),
                    "同步结束后锁必须释放");
        } finally {
            esSyncWatermarkMapper.deleteById(JOB_NAME);
        }
    }
}

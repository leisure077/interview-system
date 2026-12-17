package com.leisure.mianshiya.job.cycle;

import cn.hutool.core.collection.CollUtil;
import com.leisure.mianshiya.esdao.QuestionEsDao;
import com.leisure.mianshiya.mapper.EsSyncWatermarkMapper;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.EsSyncWatermark;
import com.leisure.mianshiya.model.entity.Question;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.client.RestHighLevelClient;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.data.elasticsearch.ElasticsearchDataAutoConfiguration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 题目 ES 同步的兜底通道：MQ 快通道丢消息、消费者进死信未处理时，由本任务按水位线补齐
 * <p>
 * 装配条件：
 * - @ConditionalOnClass({RestHighLevelClient.class, ElasticsearchRestTemplate.class})：只要 ES 客户端在 classpath 就加载
 * - @AutoConfigureAfter(ElasticsearchDataAutoConfiguration.class)：确保 ElasticsearchRestTemplate 和 QuestionEsDao 已创建
 *   之前用 @ConditionalOnBean(QuestionEsDao.class)，但条件评估时 Bean 还没注册永远返回 false。
 * <p>
 * 水位线表 es_sync_watermark 由 Job 首次调度时懒创建。
 */
@Component
@Slf4j
@ConditionalOnClass({RestHighLevelClient.class, org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate.class})
@org.springframework.boot.autoconfigure.AutoConfigureAfter(ElasticsearchDataAutoConfiguration.class)
public class IncSyncQuestionToEs {

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private QuestionEsDao questionEsDao;

    @Resource
    private EsSyncWatermarkMapper esSyncWatermarkMapper;

    @Resource
    private RedissonClient redissonClient;

    /**
     * 同步任务名，同时作为水位线主键
     */
    private static final String JOB_NAME = "incSyncQuestionToEs";

    /**
     * 分布式锁 key，多实例部署时同一时刻只有一个实例执行同步
     */
    static final String LOCK_KEY = "lock:esSync:" + JOB_NAME;

    /**
     * 每批同步入 ES 的题目数
     */
    private static final int BATCH_SIZE = 500;

    /**
     * 只同步 NOW() 之前 5 秒的数据，给长事务留出提交时间，避免其 updateTime 落在水位线之后却被漏掉
     */
    private static final long SYNC_LAG_SECONDS = 5;

    /**
     * 单次调度最多处理的批次，积压数据靠水位线在下一轮续跑，不占死调度线程
     */
    private static final int MAX_BATCHES_PER_RUN = 20;

    /**
     * 每分钟执行一次
     */
    @Scheduled(fixedRate = 60 * 1000)
    public void run() {
        RLock lock = redissonClient.getLock(LOCK_KEY);
        boolean acquired;
        try {
            // waitTime=0 抢不到立刻返回；不传 leaseTime，由 Redisson 看门狗续期，实例崩溃后锁自动过期
            acquired = lock.tryLock(0, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!acquired) {
            log.info("IncSyncQuestionToEs skipped, another instance holds the lock");
            return;
        }
        try {
            syncFromWatermark();
        } finally {
            // 看门狗因 Redis 抖动未能续期时锁可能已失效，此时 unlock 会抛 IllegalMonitorStateException
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    private void syncFromWatermark() {
        esSyncWatermarkMapper.insertIfAbsent(JOB_NAME, SYNC_LAG_SECONDS);
        EsSyncWatermark watermark = esSyncWatermarkMapper.selectById(JOB_NAME);
        Date wmTime = watermark.getWatermarkTime();
        Long wmId = watermark.getWatermarkId();
        for (int i = 0; i < MAX_BATCHES_PER_RUN; i++) {
            List<Question> questionList = questionMapper.listQuestionAfterWatermark(wmTime, wmId, SYNC_LAG_SECONDS, BATCH_SIZE);
            if (CollUtil.isEmpty(questionList)) {
                return;
            }
            List<QuestionEsDTO> questionEsDTOList = questionList.stream()
                    .map(QuestionEsDTO::objToDto)
                    .collect(Collectors.toList());
            // 写 ES 失败则异常上抛、水位线不动，下一轮整批重放（ES 按 id 覆盖，重放幂等）
            questionEsDao.saveAll(questionEsDTOList);
            Question last = questionList.get(questionList.size() - 1);
            wmTime = last.getUpdateTime();
            wmId = last.getId();
            esSyncWatermarkMapper.advanceWatermark(JOB_NAME, wmTime, wmId);
            log.info("IncSyncQuestionToEs batch {} synced, total {}, watermark {}_{}",
                    i + 1, questionList.size(), wmTime, wmId);
            if (questionList.size() < BATCH_SIZE) {
                return;
            }
        }
        log.warn("IncSyncQuestionToEs hit max batches {}, backlog will continue next tick", MAX_BATCHES_PER_RUN);
    }
}

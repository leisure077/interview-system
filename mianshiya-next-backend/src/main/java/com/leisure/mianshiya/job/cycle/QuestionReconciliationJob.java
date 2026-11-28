package com.leisure.mianshiya.job.cycle;

import cn.hutool.core.collection.CollUtil;
import com.leisure.mianshiya.cache.MultiLevelCache;
import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.Question;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.index.query.QueryBuilders;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.query.FetchSourceFilter;
import org.springframework.data.elasticsearch.core.query.NativeSearchQuery;
import org.springframework.data.elasticsearch.core.query.NativeSearchQueryBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 三端对账：以 MySQL 为准，逐块比对 ES 索引和 Redis 题目详情缓存，把漂移的数据修回来
 *
 * 快通道丢消息、消息进死信没人管、ES 整段停机、甚至 MySQL 回档，都会让派生存储和库不一致。
 * 水位线兜底任务只看"库里新产生的行"，看不见 ES/Redis 侧自己坏掉的状态，所以需要一层全量比对。
 */
// todo 取消注释开启任务
//@Component
@Slf4j
public class QuestionReconciliationJob {

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private ElasticsearchRestTemplate elasticsearchRestTemplate;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private MultiLevelCache multiLevelCache;

    @Resource
    private RabbitTemplate rabbitTemplate;

    /**
     * 每批比对的题目数
     */
    private static final int BATCH_SIZE = 500;

    /**
     * 单个 id 区间内最多取多少 ES 文档，留冗余给"库里有、ES 也有但区间内条目更多"的情况
     */
    private static final int DOC_QUERY_SIZE = BATCH_SIZE * 2;

    /**
     * 单轮最多修复条数。整批数据要重建时该跑全量同步而不是让对账任务刷爆队列
     */
    private static final int MAX_REPAIRS_PER_RUN = 1000;

    static final String LOCK_KEY = "lock:reconciliation:question";

    /**
     * 每 30 分钟对账一次
     */
    @Scheduled(fixedRate = 30 * 60 * 1000)
    public void run() {
        RLock lock = redissonClient.getLock(LOCK_KEY);
        boolean acquired;
        try {
            acquired = lock.tryLock(0, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!acquired) {
            log.info("QuestionReconciliationJob skipped, another instance holds the lock");
            return;
        }
        try {
            reconcile();
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    private void reconcile() {
        Stat stat = new Stat();
        long lastId = 0L;
        while (stat.repaired < MAX_REPAIRS_PER_RUN) {
            List<Question> rowList = questionMapper.listQuestionVersionAfterId(lastId, BATCH_SIZE);
            if (CollUtil.isEmpty(rowList)) {
                break;
            }
            long minId = rowList.get(0).getId();
            long maxId = rowList.get(rowList.size() - 1).getId();
            stat.scanned += rowList.size();
            Map<Long, QuestionEsDTO> docMap = searchDocVersions(minId, maxId);
            for (Question row : rowList) {
                QuestionEsDTO doc = docMap.remove(row.getId());
                if (doc == null) {
                    // 已删除的题目在 ES 里没有文档也算一致，没必要为此投递消息
                    if (Integer.valueOf(0).equals(row.getIsDelete())) {
                        repair(row.getId(), "doc missing", stat);
                    }
                } else if (!sameVersion(row, doc)) {
                    repair(row.getId(), "doc version differs", stat);
                }
                evictStaleCache(row, stat);
            }
            // 区间内 ES 有、库里没有的文档
            docMap.keySet().forEach(orphanId -> repair(orphanId, "orphan doc", stat));
            lastId = maxId;
            if (rowList.size() < BATCH_SIZE) {
                break;
            }
        }
        // 库里最大 id 之上残留的文档：MySQL 回档抹掉了最近的行，这些更新的文档必须清掉，
        // 否则用户能搜到库里已经不存在、再也同步不到的题目
        searchDocVersions(lastId + 1, Long.MAX_VALUE).keySet()
                .forEach(orphanId -> repair(orphanId, "doc above max id", stat));
        log.info("QuestionReconciliationJob done, scanned {} rows, es repaired {}, cache evicted {}",
                stat.scanned, stat.esRepaired, stat.cacheEvicted);
    }

    /**
     * 取一个 id 区间内所有文档的版本字段
     */
    private Map<Long, QuestionEsDTO> searchDocVersions(long minId, long maxId) {
        NativeSearchQuery searchQuery = new NativeSearchQueryBuilder()
                .withQuery(QueryBuilders.rangeQuery("id").gte(minId).lte(maxId))
                .withPageable(PageRequest.of(0, DOC_QUERY_SIZE))
                .withSourceFilter(new FetchSourceFilter(new String[]{"id", "updateTime", "isDelete"}, null))
                .build();
        SearchHits<QuestionEsDTO> searchHits = elasticsearchRestTemplate.search(searchQuery, QuestionEsDTO.class);
        if (searchHits.getTotalHits() > DOC_QUERY_SIZE) {
            log.warn("doc query truncated in range {}_{}, total {}", minId, maxId, searchHits.getTotalHits());
        }
        return searchHits.getSearchHits().stream()
                .map(SearchHit::getContent)
                .collect(Collectors.toMap(QuestionEsDTO::getId, Function.identity(), (older, newer) -> older));
    }

    private boolean sameVersion(Question row, QuestionEsDTO doc) {
        return Objects.equals(row.getIsDelete(), doc.getIsDelete())
                && row.getUpdateTime() != null && doc.getUpdateTime() != null
                && row.getUpdateTime().getTime() == doc.getUpdateTime().getTime();
    }

    /**
     * 修复一律直投同步队列，由消费端回查 MySQL 后写 ES：对账任务不直接写 ES，
     * 免得出现第二个写入方，和快通道、水位线任务互相覆盖。
     * <p>
     * 也不复用业务的 ApplicationEvent：那条链路会顺带清详情缓存，ES 落后不代表缓存陈旧，
     * 全表比对时顺手清缓存等于把有效缓存打空，读请求会一起穿透到数据库
     */
    private void repair(Long questionId, String reason, Stat stat) {
        if (stat.repaired >= MAX_REPAIRS_PER_RUN) {
            return;
        }
        stat.repaired++;
        stat.esRepaired++;
        log.info("reconciliation repair questionId {}, reason {}", questionId, reason);
        rabbitTemplate.convertAndSend(RabbitMqConfig.QUESTION_SYNC_EXCHANGE,
                RabbitMqConfig.QUESTION_SYNC_ROUTING_KEY, questionId);
    }

    /**
     * 缓存里的行比库里旧，说明写后清除丢了或者并发回源把旧值填了回来，
     * 删掉 L2 并广播各实例清掉自己的 L1，等下一次读回源
     */
    private void evictStaleCache(Question row, Stat stat) {
        String key = RedisConstant.getQuestionDetailRedisKey(row.getId());
        Question cached = multiLevelCache.peek(key, Question.class);
        if (cached == null || cached.getUpdateTime() == null) {
            return;
        }
        if (cached.getUpdateTime().getTime() != row.getUpdateTime().getTime()
                || !Objects.equals(cached.getIsDelete(), row.getIsDelete())) {
            multiLevelCache.evict(key);
            stat.cacheEvicted++;
            log.info("reconciliation evicted stale cache for questionId {}", row.getId());
        }
    }

    private static class Stat {
        private int scanned;
        private int repaired;
        private int esRepaired;
        private int cacheEvicted;
    }
}

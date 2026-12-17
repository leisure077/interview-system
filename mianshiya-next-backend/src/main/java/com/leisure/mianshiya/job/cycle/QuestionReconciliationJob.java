package com.leisure.mianshiya.job.cycle;

import cn.hutool.core.collection.CollUtil;
import com.leisure.mianshiya.cache.MultiLevelCache;
import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.Question;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.client.RestHighLevelClient;
import org.elasticsearch.index.query.QueryBuilders;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.data.elasticsearch.ElasticsearchDataAutoConfiguration;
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
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 三端对账：以 MySQL 为准，逐块比对 ES 索引和 Redis 题目详情缓存，把漂移的数据修回来
 * <p>
 * 快通道丢消息、消息进死信没人管、ES 整段停机、甚至 MySQL 回档，都会让派生存储和库不一致。
 * 水位线兜底任务只看"库里新产生的行"，看不见 ES/Redis 侧自己坏掉的状态，所以需要一层全量比对。
 * <p>
 * 装配条件：
 * - @ConditionalOnClass：starter-amqp + ES RestHighLevelClient + ElasticsearchRestTemplate 都在 classpath
 * - 两个 @AutoConfigureAfter(RabbitAutoConfiguration, ElasticsearchDataAutoConfiguration) 确保 Bean 先创建
 *   之前用 @ConditionalOnBean({RabbitTemplate.class, ElasticsearchRestTemplate.class})，但条件评估时 Bean 还没注册永远返回 false。
 */
@Component
@Slf4j
@ConditionalOnClass({RabbitTemplate.class, ConnectionFactory.class, RestHighLevelClient.class, ElasticsearchRestTemplate.class})
@org.springframework.boot.autoconfigure.AutoConfigureAfter({RabbitAutoConfiguration.class, ElasticsearchDataAutoConfiguration.class})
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

    /**
     * 比对 MySQL 行和 ES 文档的版本是否一致。
     * <p>
     * 踩坑记录：不能直接用 {@code row.getUpdateTime().getTime() == doc.getUpdateTime().getTime()}！
     * MySQL JDBC 返回的 {@link java.util.Date} 是本地时区（比如 Asia/Shanghai，UTC+8）的 epoch 毫秒，
     * 但 ES 的 {@code @Field(pattern = "yyyy-MM-dd HH:mm:ss")} 反序列化时没有时区信息，
     * Spring Data ES 的 Jackson 默认把字符串按 UTC0 解析，导致两条相同的时间字符串
     * 在 getTime() 上差了整整 8 小时 = 28,800,000 毫秒。
     * <p>
     * 正确做法：都转 {@link LocalDateTime} 再比较——LocalDateTime 没有时区概念，
     * 就是"日期+时间"的字面值，不受 JDBC 和 ES 两端时区配置的影响。
     */
    private boolean sameVersion(Question row, QuestionEsDTO doc) {
        if (!Objects.equals(row.getIsDelete(), doc.getIsDelete())) {
            return false;
        }
        LocalDateTime rowTime = toLocalDateTime(row.getUpdateTime());
        LocalDateTime docTime = toLocalDateTime(doc.getUpdateTime());
        if (rowTime == null || docTime == null) {
            return rowTime == docTime;
        }
        if (!rowTime.equals(docTime)) {
            // 差异打出来便于排查：时区差 / 精度差 / 真不同步
            log.debug("[Reconcile] version mismatch questionId={} mysql={} es={}",
                    row.getId(), rowTime, docTime);
            return false;
        }
        return true;
    }

    private LocalDateTime toLocalDateTime(java.util.Date d) {
        if (d == null) return null;
        // Date → LocalDateTime 视为系统默认时区（MySQL JDBC 也是系统时区解析的）
        return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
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
                RabbitMqConfig.QUESTION_SYNC_ROUTING_KEY, questionId,
                new CorrelationData("reconcile-questionId-" + questionId));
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

package com.leisure.mianshiya.job.cycle;

import com.leisure.mianshiya.cache.MultiLevelCache;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.esdao.QuestionEsDao;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.service.QuestionService;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import javax.annotation.Resource;
import java.util.Date;
import java.util.Optional;

/**
 * 三端对账任务：分别制造 ES 缺文档、ES 文档陈旧、ES 多余文档、Redis 缓存陈旧四种漂移，验证都能收敛
 */
@SpringBootTest
@Slf4j
public class QuestionReconciliationJobTest {

    @Resource
    private QuestionService questionService;

    @Resource
    private QuestionEsDao questionEsDao;

    @Resource
    private ElasticsearchRestTemplate elasticsearchRestTemplate;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private MultiLevelCache multiLevelCache;

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private RabbitTemplate rabbitTemplate;

    private QuestionReconciliationJob job;

    private Question question;

    @BeforeEach
    void setUp() {
        job = new QuestionReconciliationJob();
        ReflectionTestUtils.setField(job, "questionMapper", questionMapper);
        ReflectionTestUtils.setField(job, "elasticsearchRestTemplate", elasticsearchRestTemplate);
        ReflectionTestUtils.setField(job, "redissonClient", redissonClient);
        ReflectionTestUtils.setField(job, "multiLevelCache", multiLevelCache);
        ReflectionTestUtils.setField(job, "rabbitTemplate", rabbitTemplate);
        question = questionService.list().get(0);
    }

    @Test
    void repairsMissingEsDoc() throws InterruptedException {
        questionEsDao.deleteById(question.getId());
        refresh();
        Assertions.assertFalse(questionEsDao.findById(question.getId()).isPresent());

        job.run();

        QuestionEsDTO doc = awaitDoc(question.getId(), true);
        Assertions.assertEquals(question.getTitle(), doc.getTitle());
    }

    @Test
    void repairsStaleEsDoc() throws InterruptedException {
        // 模拟 ES 文档停在旧版本（丢消息 / 死信未处理）
        QuestionEsDTO staleDoc = questionEsDao.findById(question.getId()).orElseThrow();
        staleDoc.setPriority(999);
        staleDoc.setUpdateTime(new Date(0));
        questionEsDao.save(staleDoc);
        refresh();

        job.run();

        // 消费端回查 MySQL 后重写，版本号和业务字段都应回到库里的值
        for (int i = 0; i < 40 && !sameUpdateTime(question.getUpdateTime(), peekDoc(question.getId())); i++) {
            Thread.sleep(250);
            refresh();
        }
        QuestionEsDTO repaired = questionEsDao.findById(question.getId()).orElseThrow();
        Assertions.assertEquals(question.getUpdateTime().getTime(), repaired.getUpdateTime().getTime());
        Assertions.assertEquals(question.getPriority(), repaired.getPriority());
    }

    @Test
    void deletesOrphanEsDoc() throws InterruptedException {
        // 模拟 MySQL 回档：库里的行没了，ES 还留着更新的文档
        long orphanId = 999999999999L;
        QuestionEsDTO orphan = QuestionEsDTO.objToDto(question);
        orphan.setId(orphanId);
        questionEsDao.save(orphan);
        refresh();
        Assertions.assertTrue(questionEsDao.findById(orphanId).isPresent());

        job.run();

        awaitDoc(orphanId, false);
    }

    @Test
    void evictsStaleRedisCache() {
        String key = RedisConstant.getQuestionDetailRedisKey(question.getId());
        multiLevelCache.evict(key);
        // 模拟缓存里还停在旧版本（写后清除丢了 / 并发回源填了旧值）
        Question stale = new Question();
        stale.setId(question.getId());
        stale.setTitle("旧标题");
        stale.setIsDelete(0);
        stale.setUpdateTime(new Date(0));
        Assertions.assertNotNull(multiLevelCache.get(key, Question.class, 600, () -> stale));

        job.run();

        Assertions.assertNull(multiLevelCache.peek(key, Question.class), "比库里旧的详情缓存必须被清掉");
    }

    @Test
    void keepsFreshCacheAndConsistentDocs() throws InterruptedException {
        String key = RedisConstant.getQuestionDetailRedisKey(question.getId());
        // 先清掉再回源，保证缓存里是库里当前的行
        questionService.invalidateQuestionCache(question.getId());
        Assertions.assertNotNull(questionService.getQuestionWithCache(question.getId()));
        Assertions.assertNotNull(multiLevelCache.peek(key, Question.class), "回源后应写入缓存");

        job.run();

        Assertions.assertNotNull(multiLevelCache.peek(key, Question.class),
                "一致的缓存不该被清理，否则对账等于把缓存打空");
        awaitDoc(question.getId(), true);
        Assertions.assertEquals(question.getUpdateTime().getTime(), peekDoc(question.getId()).getTime(),
                "对账不应改动已一致文档的版本");
    }

    private boolean sameUpdateTime(Date expected, Date actual) {
        return actual != null && expected.getTime() == actual.getTime();
    }

    private Date peekDoc(Long id) {
        return questionEsDao.findById(id).map(QuestionEsDTO::getUpdateTime).orElse(null);
    }

    private void refresh() {
        elasticsearchRestTemplate.indexOps(QuestionEsDTO.class).refresh();
    }

    /**
     * 修复走 MQ 异步链路，轮询等它落地；present=false 表示等文档消失
     */
    private QuestionEsDTO awaitDoc(Long id, boolean present) throws InterruptedException {
        for (int i = 0; i < 40; i++) {
            refresh();
            Optional<QuestionEsDTO> doc = questionEsDao.findById(id);
            if (doc.isPresent() == present) {
                return doc.orElse(null);
            }
            Thread.sleep(250);
        }
        Assertions.fail("对账修复未在 10 秒内生效，questionId " + id + "，期望存在=" + present);
        return null;
    }
}

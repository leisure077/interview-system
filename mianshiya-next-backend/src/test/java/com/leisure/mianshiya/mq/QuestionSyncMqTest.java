package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.esdao.QuestionEsDao;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.service.QuestionService;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;

import javax.annotation.Resource;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * 题目变更 -> MQ -> ES 的端到端测试
 */
@SpringBootTest
@Slf4j
public class QuestionSyncMqTest {

    @Resource
    private QuestionService questionService;

    @Resource
    private QuestionEsDao questionEsDao;

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;

    @Resource
    private RabbitAdmin rabbitAdmin;

    @Resource
    private RedissonClient redissonClient;

    private static final String TITLE_PREFIX = "MQ端到端验证-";

    private static final long TIMEOUT_MILLIS = 10_000;

    @Test
    void questionChangePropagatesToEs() throws InterruptedException {
        String title = TITLE_PREFIX + System.currentTimeMillis();
        Question question = new Question();
        question.setTitle(title);
        question.setTags("[\"测试标签\"]");
        question.setUserId(1L);
        Assertions.assertTrue(questionService.save(question));
        long questionId = question.getId();
        log.info("test question id {}", questionId);

        applicationEventPublisher.publishEvent(questionId);
        awaitDoc(questionId, doc -> title.equals(doc.getTitle()));

        // 改名：消费端回查数据库，ES 拿到的是最新值
        String updatedTitle = title + "-已更新";
        Question updateRequest = new Question();
        updateRequest.setId(questionId);
        updateRequest.setTitle(updatedTitle);
        Assertions.assertTrue(questionService.updateById(updateRequest));
        applicationEventPublisher.publishEvent(questionId);
        awaitDoc(questionId, doc -> updatedTitle.equals(doc.getTitle()));

        // 逻辑删除也要镜像到 ES（消费端查询绕过逻辑删除过滤）
        Assertions.assertTrue(questionService.removeById(questionId));
        applicationEventPublisher.publishEvent(questionId);
        awaitDoc(questionId, doc -> Integer.valueOf(1).equals(doc.getIsDelete()));

        // 重复投递：消费端按 id 覆盖写，消息被正常消费完、既不积压也不进死信
        applicationEventPublisher.publishEvent(questionId);
        applicationEventPublisher.publishEvent(questionId);
        Thread.sleep(3000);
        Assertions.assertEquals(0, messageCount(RabbitMqConfig.QUESTION_SYNC_QUEUE));
        Assertions.assertEquals(0, messageCount(RabbitMqConfig.QUESTION_SYNC_DEAD_QUEUE));

        // 同一个变更事件还要负责让详情缓存失效
        RBucket<Question> cacheBucket = redissonClient.getBucket(RedisConstant.getQuestionDetailRedisKey(questionId));
        cacheBucket.set(question, 10, TimeUnit.MINUTES);
        applicationEventPublisher.publishEvent(questionId);
        Assertions.assertFalse(cacheBucket.isExists(), "题目变更后详情缓存必须被清掉");
    }

    private int messageCount(String queueName) {
        return rabbitAdmin.getQueueInfo(queueName).getMessageCount();
    }

    /**
     * 按条件轮询异步消费结果：只等"文档出现"会读到上一轮的同 id 旧文档
     */
    private QuestionEsDTO awaitDoc(long questionId, Predicate<QuestionEsDTO> condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
        QuestionEsDTO last = null;
        while (System.currentTimeMillis() < deadline) {
            Optional<QuestionEsDTO> doc = questionEsDao.findById(questionId);
            if (doc.isPresent()) {
                last = doc.get();
                if (condition.test(last)) {
                    return last;
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("ES 文档 " + questionId + " 未在 " + TIMEOUT_MILLIS + "ms 内满足预期，最后状态 " + last);
    }
}

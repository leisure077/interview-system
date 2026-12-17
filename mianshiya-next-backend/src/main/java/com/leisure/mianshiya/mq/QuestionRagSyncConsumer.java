package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.agent.rag.RagIndexService;
import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.entity.Question;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;
import java.time.Duration;

/**
 * 消费题目变更消息，重建该题的 RAG 切片。
 * <p>
 * 装配条件：
 * - @ConditionalOnClass({RabbitTemplate.class, ConnectionFactory.class})：只要 starter-amqp 在 classpath 就加载
 * - @AutoConfigureAfter(RabbitAutoConfiguration.class)：确保 RabbitTemplate Bean 已创建
 *   之前用 @ConditionalOnBean(RabbitTemplate.class)，但条件评估时 Bean 还没注册永远返回 false。
 * <p>
 * 幂等：同 QuestionSyncConsumer，Redis setIfAbsent 去重 + ragIndexService.rebuild(questionId, ...) 本身是覆盖式写入。
 */
@Component
@Slf4j
@ConditionalOnClass({RabbitTemplate.class, ConnectionFactory.class})
@org.springframework.boot.autoconfigure.AutoConfigureAfter(RabbitAutoConfiguration.class)
public class QuestionRagSyncConsumer {

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private RagIndexService ragIndexService;

    @Resource
    private RedissonClient redissonClient;

    /**
     * 幂等 key 前缀：独立于 sync queue，同一 questionId 被两个队列同时投递时各自去重
     */
    private static final String DEDUP_PREFIX = "mq:consumed:" + RabbitMqConfig.QUESTION_RAG_QUEUE + ":";
    private static final long DEDUP_TTL_MINUTES = 10;

    @RabbitListener(queues = RabbitMqConfig.QUESTION_RAG_QUEUE)
    public void onQuestionChanged(Long questionId, Message message, Channel channel) {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            Boolean first = redissonClient.getBucket(DEDUP_PREFIX + questionId)
                    .setIfAbsent("1", Duration.ofMinutes(DEDUP_TTL_MINUTES));
            if (first != null && !first) {
                log.debug("[MQ][Dedup] 重复投递跳过 queue={}, questionId={}", RabbitMqConfig.QUESTION_RAG_QUEUE, questionId);
                channel.basicAck(deliveryTag, false);
                return;
            }
        } catch (Exception dedupEx) {
            log.warn("[MQ][Dedup] Redis 不可用，降级为无去重消费 questionId={}", questionId, dedupEx);
        }
        try {
            Question question = questionMapper.getQuestionByIdWithDelete(questionId);
            // 删题是逻辑删除：行还在但 isDelete=1，必须按标记分流，否则会把已删题目重新索引进 RAG
            if (question == null || Integer.valueOf(1).equals(question.getIsDelete())) {
                ragIndexService.deleteByQuestionId(questionId);
            } else {
                ragIndexService.rebuild(questionId, question);
            }
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("QuestionRagSyncConsumer failed, questionId {}", questionId, e);
            try {
                channel.basicNack(deliveryTag, false, false);
            } catch (IOException ioException) {
                log.error("QuestionRagSyncConsumer nack failed, deliveryTag {}", deliveryTag, ioException);
            }
        }
    }
}

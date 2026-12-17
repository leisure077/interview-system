package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.esdao.QuestionEsDao;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.Question;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.client.RestHighLevelClient;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;
import java.time.Duration;

/**
 * 消费题目变更消息，回查 MySQL 后镜像到 ES。
 * <p>
 * 装配条件：
 * - @ConditionalOnClass：starter-amqp + ES RestHighLevelClient 都在 classpath
 * - @AutoConfigureAfter(RabbitAutoConfiguration.class)：确保 RabbitTemplate Bean 已创建
 *   之前用 @ConditionalOnBean({RabbitTemplate.class, QuestionEsDao.class})，但条件评估时 Bean 还没注册永远返回 false。
 * <p>
 * 幂等：用 Redis setIfAbsent 做消费去重（TTL 10min），同一个 queue + questionId 只处理一次。
 * 消息体只带 id、一律回查数据库 + ES 按 id 覆盖写入，本身也是幂等的——Redis 去重是快速路：
 * 减少重复回源 MySQL 和重复写 ES 的开销。Redis 抖动（setIfAbsent 返回 null）时视为"没消费过"继续走业务，
 * 最差情况是同一条消息重复处理两次，但因为 ES 覆盖写所以不会产生脏数据。
 */
@Component
@Slf4j
@ConditionalOnClass({RabbitTemplate.class, ConnectionFactory.class, RestHighLevelClient.class})
@org.springframework.boot.autoconfigure.AutoConfigureAfter(RabbitAutoConfiguration.class)
public class QuestionSyncConsumer {

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private QuestionEsDao questionEsDao;

    @Resource
    private RedissonClient redissonClient;

    /**
     * 幂等 key 前缀：不同 queue 独立，同一个 questionId 被 sync-queue 和 rag-queue 同时投递时各自去重
     */
    private static final String DEDUP_PREFIX = "mq:consumed:" + RabbitMqConfig.QUESTION_SYNC_QUEUE + ":";
    /**
     * 去重 TTL：覆盖死信重投、水位线重放、对账修复的时间窗口，超过后允许重新消费（ES 覆盖写本身幂等）
     */
    private static final long DEDUP_TTL_MINUTES = 10;

    /**
     * 消息只带 id、状态一律回查数据库：重复投递和乱序都收敛到最新值，无需额外幂等表
     */
    @RabbitListener(queues = RabbitMqConfig.QUESTION_SYNC_QUEUE)
    public void onQuestionChanged(Long questionId, Message message, Channel channel) {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        // 幂等快速路：Redis setIfAbsent，false=重复消息 → 直接 ACK 丢弃，不走回源/写 ES
        try {
            Boolean first = redissonClient.getBucket(DEDUP_PREFIX + questionId)
                    .setIfAbsent("1", Duration.ofMinutes(DEDUP_TTL_MINUTES));
            if (first != null && !first) {
                log.debug("[MQ][Dedup] 重复投递跳过 queue={}, questionId={}", RabbitMqConfig.QUESTION_SYNC_QUEUE, questionId);
                channel.basicAck(deliveryTag, false);
                return;
            }
            // first == null：Redis 抖动，保守处理——视为"没消费过"继续业务
            // first == true：首次消费，正常走
        } catch (Exception dedupEx) {
            // Redis 异常不能丢 MQ 消息，降级跳过去重继续业务
            log.warn("[MQ][Dedup] Redis 不可用，降级为无去重消费 questionId={}", questionId, dedupEx);
        }
        try {
            Question question = questionMapper.getQuestionByIdWithDelete(questionId);
            // 删题是逻辑删除：行还在但 isDelete=1，必须按标记分流，否则已删题目会残留在 ES 搜索里
            if (question == null || Integer.valueOf(1).equals(question.getIsDelete())) {
                questionEsDao.deleteById(questionId);
            } else {
                questionEsDao.save(QuestionEsDTO.objToDto(question));
            }
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("QuestionSyncConsumer failed, questionId {}", questionId, e);
            try {
                channel.basicNack(deliveryTag, false, false);
            } catch (IOException ioException) {
                log.error("QuestionSyncConsumer nack failed, deliveryTag {}", deliveryTag, ioException);
            }
        }
    }
}

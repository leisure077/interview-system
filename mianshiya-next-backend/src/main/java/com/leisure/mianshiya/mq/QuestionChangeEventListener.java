package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.service.QuestionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import javax.annotation.Resource;

/**
 * 题目变更后的下游动作：作废相关缓存、投递 ES 同步消息。
 * <p>
 * 装配条件：
 * - @ConditionalOnClass({RabbitTemplate.class, ConnectionFactory.class})：只要 starter-amqp 在 classpath 就加载
 * - @AutoConfigureAfter(RabbitAutoConfiguration.class)：确保 RabbitTemplate 已被 RabbitMqConfig#rabbitTemplate 创建（@Primary）
 *   之前用 @ConditionalOnBean(RabbitTemplate.class) 在 Bean 方法上判断，但条件评估阶段 Bean 还没注册，永远返回 false。
 * <p>
 * 每条消息都带 CorrelationData 让 RabbitMqConfig#rabbitTemplate 的 ConfirmCallback 能精确知道
 * Broker NACK 了哪条业务消息（如 correlation.id = "sync-questionId-123"）。
 */
@Component
@Slf4j
@ConditionalOnClass({RabbitTemplate.class, org.springframework.amqp.rabbit.connection.ConnectionFactory.class})
@org.springframework.boot.autoconfigure.AutoConfigureAfter(RabbitAutoConfiguration.class)
public class QuestionChangeEventListener {

    @Resource
    private RabbitTemplate rabbitTemplate;

    @Resource
    private QuestionService questionService;

    /**
     * AFTER_COMMIT 保证事务回滚时不会发出消息；fallbackExecution 让无事务的写操作也能立即投递
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onQuestionChanged(Long questionId) {
        questionService.invalidateQuestionCache(questionId);
        MessagePostProcessor tracePostProcessor = new TraceIdPostProcessor();
        log.info("[MQ] 发送 ES 同步消息 questionId={}", questionId);
        rabbitTemplate.convertAndSend(RabbitMqConfig.QUESTION_SYNC_EXCHANGE,
                RabbitMqConfig.QUESTION_SYNC_ROUTING_KEY, questionId,
                tracePostProcessor, new CorrelationData("sync-questionId-" + questionId));
        log.info("[MQ] 发送 RAG 同步消息 questionId={}", questionId);
        rabbitTemplate.convertAndSend(RabbitMqConfig.QUESTION_RAG_EXCHANGE,
                RabbitMqConfig.QUESTION_RAG_ROUTING_KEY, questionId,
                tracePostProcessor, new CorrelationData("rag-questionId-" + questionId));
    }
}

package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.service.QuestionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import javax.annotation.Resource;

/**
 * 题目变更后的下游动作：作废相关缓存、投递 ES 同步消息。
 * <p>
 * 装配条件用配置属性而不是 @ConditionalOnBean(RabbitTemplate)：RabbitTemplate 由 RabbitAutoConfiguration
 * 注册，晚于组件扫描阶段的条件评估，@ConditionalOnBean 在普通 @Component 上永远为 false——
 * 这曾导致题目增量同步（ES 搜索 + RAG）整条链路静默失效，只有全量重建在起作用。
 * 未配置 spring.rabbitmq.host 时跳过装配，避免硬依赖炸掉主链路。
 */
@Component
@Slf4j
@ConditionalOnProperty(name = "spring.rabbitmq.host")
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
        log.info("send question sync message, questionId {}", questionId);
        rabbitTemplate.convertAndSend(RabbitMqConfig.QUESTION_SYNC_EXCHANGE,
                RabbitMqConfig.QUESTION_SYNC_ROUTING_KEY, questionId);
        log.info("send question rag message, questionId {}", questionId);
        rabbitTemplate.convertAndSend(RabbitMqConfig.QUESTION_RAG_EXCHANGE,
                RabbitMqConfig.QUESTION_RAG_ROUTING_KEY, questionId);
    }
}

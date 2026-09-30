package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.config.RabbitMqConfig;
import com.leisure.mianshiya.service.QuestionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import javax.annotation.Resource;

/**
 * 题目变更后的下游动作：清 Redis 详情缓存、投递 ES 同步消息
 */
@Component
@Slf4j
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
        questionService.evictQuestionCache(questionId);
        log.info("send question sync message, questionId {}", questionId);
        rabbitTemplate.convertAndSend(RabbitMqConfig.QUESTION_SYNC_EXCHANGE,
                RabbitMqConfig.QUESTION_SYNC_ROUTING_KEY, questionId);
    }
}

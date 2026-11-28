package com.leisure.mianshiya.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 题目 ES 同步的消息队列拓扑
 */
@Configuration
public class RabbitMqConfig {

    public static final String QUESTION_SYNC_EXCHANGE = "question.sync.exchange";

    public static final String QUESTION_SYNC_QUEUE = "question.sync.queue";

    public static final String QUESTION_SYNC_ROUTING_KEY = "question.sync";

    public static final String QUESTION_SYNC_DLX = "question.sync.dlx";

    public static final String QUESTION_SYNC_DEAD_QUEUE = "question.sync.dead.queue";

    public static final String QUESTION_RAG_EXCHANGE = "question.rag.exchange";

    public static final String QUESTION_RAG_QUEUE = "question.rag.queue";

    public static final String QUESTION_RAG_ROUTING_KEY = "question.rag";

    public static final String QUESTION_RAG_DLX = "question.rag.dlx";

    public static final String QUESTION_RAG_DEAD_QUEUE = "question.rag.dead.queue";

    @Bean
    public DirectExchange questionSyncExchange() {
        return new DirectExchange(QUESTION_SYNC_EXCHANGE, true, false);
    }

    /**
     * 消费失败的消息不 requeue，靠队列参数直接路由到死信交换机，避免毒消息反复打满消费者
     */
    @Bean
    public Queue questionSyncQueue() {
        return QueueBuilder.durable(QUESTION_SYNC_QUEUE)
                .deadLetterExchange(QUESTION_SYNC_DLX)
                .deadLetterRoutingKey(QUESTION_SYNC_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding questionSyncBinding(Queue questionSyncQueue, DirectExchange questionSyncExchange) {
        return BindingBuilder.bind(questionSyncQueue).to(questionSyncExchange).with(QUESTION_SYNC_ROUTING_KEY);
    }

    @Bean
    public DirectExchange questionSyncDlx() {
        return new DirectExchange(QUESTION_SYNC_DLX, true, false);
    }

    @Bean
    public Queue questionSyncDeadQueue() {
        return QueueBuilder.durable(QUESTION_SYNC_DEAD_QUEUE).build();
    }

    @Bean
    public Binding questionSyncDeadBinding(Queue questionSyncDeadQueue, DirectExchange questionSyncDlx) {
        return BindingBuilder.bind(questionSyncDeadQueue).to(questionSyncDlx).with(QUESTION_SYNC_ROUTING_KEY);
    }

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public DirectExchange questionRagExchange() {
        return new DirectExchange(QUESTION_RAG_EXCHANGE, true, false);
    }

    @Bean
    public Queue questionRagQueue() {
        return QueueBuilder.durable(QUESTION_RAG_QUEUE)
                .deadLetterExchange(QUESTION_RAG_DLX)
                .deadLetterRoutingKey(QUESTION_RAG_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding questionRagBinding(Queue questionRagQueue, DirectExchange questionRagExchange) {
        return BindingBuilder.bind(questionRagQueue).to(questionRagExchange).with(QUESTION_RAG_ROUTING_KEY);
    }

    @Bean
    public DirectExchange questionRagDlx() {
        return new DirectExchange(QUESTION_RAG_DLX, true, false);
    }

    @Bean
    public Queue questionRagDeadQueue() {
        return QueueBuilder.durable(QUESTION_RAG_DEAD_QUEUE).build();
    }

    @Bean
    public Binding questionRagDeadBinding(Queue questionRagDeadQueue, DirectExchange questionRagDlx) {
        return BindingBuilder.bind(questionRagDeadQueue).to(questionRagDlx).with(QUESTION_RAG_ROUTING_KEY);
    }
}

package com.leisure.mianshiya.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * 题目 ES 同步的消息队列拓扑 + 生产者可靠性配置
 * <p>
 * 生产者"三件套"：
 * 1. publisher-confirm-type=correlated + ConfirmCallback → Broker 收到并落盘后回调 ACK/NACK
 * 2. publisher-returns=true + ReturnsCallback → 路由失败（队列不存在等）时回调，不会静默丢消息
 * 3. BeforePublishPostProcessor 强制 MessageDeliveryMode.PERSISTENT → 消息持久化（队列 durable 已在各 Queue Bean 声明）
 * <p>
 * 装配条件：
 * - @ConditionalOnClass：只要 spring-boot-starter-amqp 在 classpath 就加载（否则 RabbitAutoConfiguration 本身也不会加载）
 * - @AutoConfigureAfter(RabbitAutoConfiguration.class)：保证在 Spring Boot 自动配置之后——RabbitConnectionFactoryCreator#rabbitConnectionFactory
 *   先创建 ConnectionFactory，然后我们的 @Primary RabbitTemplate 再注入它创建。
 *   之前用 @ConditionalOnBean(ConnectionFactory.class) 在 Bean 方法上判断，但条件评估阶段 Bean 还没注册，永远返回 false。
 * <p>
 * 业务侧通过 convertAndSend(..., new CorrelationData("questionId-" + questionId)) 把业务 id 传进来，
 * ConfirmCallback 里就能精确知道是哪条消息 NACK 了。
 */
@Configuration
@Slf4j
@ConditionalOnClass({RabbitTemplate.class, ConnectionFactory.class})
@org.springframework.boot.autoconfigure.AutoConfigureAfter(RabbitAutoConfiguration.class)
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

    /**
     * @Primary 覆盖 Spring Boot 默认自动配置的 RabbitTemplate，
     * 以便 QuestionChangeEventListener / QuestionReconciliationJob 注入到带 ConfirmCallback + ReturnsCallback 的实例。
     * <p>
     * 强制 mandatory=true + publisher-returns=true：队列不存在、路由失败等情况会触发 ReturnsCallback 而不是静默丢消息。
     * 强制 BeforePublishPostProcessor 设置 MessageDeliveryMode.PERSISTENT：确保消息持久化到磁盘（配合队列 durable），
     * 避免调用方遗漏导致 Broker 重启丢消息。
     * <p>
     * @ConditionalOnMissingBean 确保只在 Spring Boot 自动配置还没创建 RabbitTemplate 时创建——
     * RabbitAutoConfiguration.RabbitTemplateConfiguration#rabbitTemplate 本身就有 @ConditionalOnMissingBean(RabbitTemplate.class)
     * 但我们的 @Primary 会覆盖它，这里的逻辑是：两个 Bean 方法都执行，@Primary 的优先。
     */
    @Bean
    @Primary
    @ConditionalOnMissingBean(RabbitTemplate.class)
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter messageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(messageConverter);
        // 路由失败时必须触发 ReturnsCallback（配合 yml 里的 publisher-returns: true）
        template.setMandatory(true);

        // ConfirmCallback：Broker 收到并落盘后回调。
        // correlationData.getId() 就是业务侧传进来的 CorrelationData（如 "questionId-123"）
        template.setConfirmCallback((CorrelationData correlationData, boolean ack, String cause) -> {
            if (ack) {
                log.debug("[MQ][Confirm] ACK correlation={}",
                        correlationData != null ? correlationData.getId() : "no-correlation");
            } else {
                log.error("[MQ][Confirm] NACK correlation={}, cause={}",
                        correlationData != null ? correlationData.getId() : "no-correlation",
                        cause);
            }
        });

        // ReturnsCallback：消息被 Broker 路由丢弃时触发（队列不存在、交换机名错、routingKey 不匹配等）
        template.setReturnsCallback(returned -> {
            log.error("[MQ][Return] 路由丢弃 msgId={}, exchange={}, routingKey={}, reply={}, body.len={}",
                    returned.getMessage().getMessageProperties().getMessageId(),
                    returned.getExchange(),
                    returned.getRoutingKey(),
                    returned.getReplyText(),
                    returned.getMessage().getBody() != null ? returned.getMessage().getBody().length : 0);
        });

        // 强制 PERSISTENT：确保消息写盘后才返回，配合 durable 队列抵御 Broker 重启
        // 放在 setBeforePublishPostProcessors 里统一设置，避免调用方遗漏
        MessagePostProcessor forcePersistent = message -> {
            message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            return message;
        };
        template.setBeforePublishPostProcessors(forcePersistent);

        return template;
    }
}

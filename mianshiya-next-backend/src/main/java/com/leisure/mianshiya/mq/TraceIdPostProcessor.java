package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.config.TraceContext;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.stereotype.Component;

/**
 * RabbitMQ 生产端 traceId 透传。
 * <p>
 * 用法：rabbitTemplate.convertAndSend(exchange, routingKey, payload, new TraceIdPostProcessor())
 * 当前线程 MDC 有 traceId 就塞到 Message Header，没有则不塞（消费端会自行生成）。
 */
@Component
public class TraceIdPostProcessor implements MessagePostProcessor {

    @Override
    public Message postProcessMessage(Message message) {
        String traceId = TraceContext.current();
        if (traceId != null) {
            message.getMessageProperties().setHeader(TraceContext.HEADER, traceId);
        }
        return message;
    }
}

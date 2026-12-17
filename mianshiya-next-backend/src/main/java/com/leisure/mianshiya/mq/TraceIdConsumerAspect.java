package com.leisure.mianshiya.mq;

import com.leisure.mianshiya.config.TraceContext;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

/**
 * RabbitMQ 消费端 traceId 注入切面。
 * <p>
 * 拦截所有 @RabbitListener 方法：从 Message Header 取 traceId 塞 MDC，
 * 没有则生成新的（定时任务类消费者的 traceId 由自己的切面生成）。
 * 方法执行完 finally 清理，避免消费线程池复用串号。
 * <p>
 * 切面优先级：@Around 必须比 Spring 的消息转换器执行顺序早，
 * 否则 Message 对象可能还没绑定到参数。用默认优先级即可。
 */
@Aspect
@Component
@Slf4j
public class TraceIdConsumerAspect {

    @Around("@annotation(org.springframework.amqp.rabbit.annotation.RabbitListener)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        String traceId = extractFromArgs(pjp.getArgs());
        if (traceId == null) {
            traceId = TraceContext.generate();
            log.debug("[Trace] MQ 消费端未收到 traceId Header，自生成 {}", traceId);
        }
        TraceContext.set(traceId);
        try {
            return pjp.proceed();
        } finally {
            TraceContext.clear();
        }
    }

    private String extractFromArgs(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof Message) {
                Object header = ((Message) arg).getMessageProperties().getHeader(TraceContext.HEADER);
                if (header != null) {
                    return TraceContext.normalize(header.toString());
                }
            }
        }
        return null;
    }
}

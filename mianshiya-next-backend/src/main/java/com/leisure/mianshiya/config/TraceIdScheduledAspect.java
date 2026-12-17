package com.leisure.mianshiya.config;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/**
 * @Scheduled 定时任务 traceId 注入。
 * <p>
 * 定时任务由 Spring SchedulingTaskExecutor 触发，没有 HTTP 请求上下文，
 * 每次触发自动生成独立 traceId，格式前缀 "sched-" 便于 grep 区分。
 */
@Aspect
@Component
@Slf4j
public class TraceIdScheduledAspect {

    @Around("@annotation(org.springframework.scheduling.annotation.Scheduled)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        String traceId = "sched-" + TraceContext.generate();
        TraceContext.set(traceId);
        try {
            return pjp.proceed();
        } finally {
            TraceContext.clear();
        }
    }
}

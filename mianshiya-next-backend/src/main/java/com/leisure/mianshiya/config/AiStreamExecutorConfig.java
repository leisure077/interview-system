package com.leisure.mianshiya.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * AI 流式讲解专用线程池。
 * <p>
 * 一次流式生成会把执行线程占满整个生成过程（真实模型是秒级到十几秒），不能占用 Tomcat 的请求线程，
 * 否则十几个用户同时点「让 AI 讲讲」就能把整站接口拖死。
 * <p>
 * 队列打满时用 AbortPolicy 直接拒绝，由接口给前端一个明确的「当前人多」事件；
 * 不用 CallerRunsPolicy，那等于把活儿推回 Tomcat 线程，这个池子就白建了。
 */
@Configuration
public class AiStreamExecutorConfig {

    @Bean("aiStreamExecutor")
    public ThreadPoolTaskExecutor aiStreamExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(64);
        executor.setThreadNamePrefix("ai-stream-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setTaskDecorator(new MdcTaskDecorator()); // traceId 跨线程池透传
        executor.initialize();
        return executor;
    }
}

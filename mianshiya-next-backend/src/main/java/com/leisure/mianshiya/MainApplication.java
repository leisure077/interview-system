package com.leisure.mianshiya;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 主类（项目启动入口）
 * */
// todo 如需开启 Redis，须移除 exclude 中的内容
// @SpringBootApplication(exclude = {RedisAutoConfiguration.class})
@SpringBootApplication
@MapperScan("com.leisure.mianshiya.mapper")
@EnableScheduling
@EnableAspectJAutoProxy(proxyTargetClass = true, exposeProxy = true)
public class MainApplication {

    /**
     * 显式定义 TaskScheduler。
     * <p>
     * 背景：Spring Boot 的 TaskSchedulingAutoConfiguration#taskScheduler 有
     * {@code @ConditionalOnMissingBean({SchedulingConfigurer.class, TaskScheduler.class, ScheduledExecutorService.class})}。
     * Spring Session 的 RedisHttpSessionConfiguration$SessionCleanupConfiguration 恰好实现了 SchedulingConfigurer，
     * 导致自动配置判定"用户自己管了调度"而跳过创建 TaskScheduler，结果就是 @EnableScheduling 找不到执行器、
     * 所有 @Scheduled 方法（水位线 Job、对账 Job）都不会触发。
     * <p>
     * 显式声明后 TaskScheduler Bean 存在，@EnableScheduling 正常工作；Spring Session 的 SchedulingConfigurer
     * 仍然会用同一个 TaskScheduler 做 session 清理，互不冲突。
     */
    @Bean
    public TaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(5);
        scheduler.setThreadNamePrefix("mianshiya-schedule-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        return scheduler;
    }

    public static void main(String[] args) {
        SpringApplication.run(MainApplication.class, args);
    }

}

package com.leisure.mianshiya.config;

import org.springframework.core.task.TaskDecorator;

/**
 * 异步线程池 MDC 传播。
 * <p>
 * 提交任务时把当前线程 MDC 里的 traceId 拷贝到子线程，任务执行完清理。
 * 注册到 aiStreamExecutor（AI 流式专用线程池）后，SSE 生成、Agent 对话等
 * 在 ai-stream-* 线程执行的逻辑能自动继承 HTTP 入口的 traceId。
 */
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        String traceId = TraceContext.current();
        return () -> {
            try {
                if (traceId != null) {
                    TraceContext.set(traceId);
                }
                runnable.run();
            } finally {
                TraceContext.clear();
            }
        };
    }
}

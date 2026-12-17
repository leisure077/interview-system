package com.leisure.mianshiya.config;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * HTTP 入站 traceId 注入。
 * <p>
 * 顺序：Ordered.HIGHEST_PRECEDENCE + 10 —— 排在 BlackIpFilter（HIGHEST_PRECEDENCE）之后、
 * Sa-Token Filter 和业务 Controller 之前。这样黑名单拦截的请求也能带上 traceId。
 * <p>
 * OncePerRequestFilter 保证异步 dispatch 不重复注入。SseEmitter 的 onCompletion/onTimeout 回调
 * 不在此 Filter 的 MDC 上下文里，需在 Controller 层显式传递 traceId（见 AgentController）。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TraceIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws ServletException, IOException {
        String traceId = TraceContext.normalize(req.getHeader(TraceContext.HEADER));
        if (traceId == null) {
            traceId = TraceContext.generate();
        }
        TraceContext.set(traceId);
        resp.setHeader(TraceContext.HEADER, traceId);
        try {
            chain.doFilter(req, resp);
        } finally {
            TraceContext.clear();
        }
    }
}

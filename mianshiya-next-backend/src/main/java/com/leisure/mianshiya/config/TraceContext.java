package com.leisure.mianshiya.config;

import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 全链路 traceId 工具类。
 * <p>
 * 集中管理 MDC 读写，所有组件只调此类，不直接 MDC.put/remove。
 * 格式校验防 Header 注入，单一入口方便后续扩展采样、业务字段。
 */
public final class TraceContext {

    public static final String MDC_KEY = "traceId";
    public static final String HEADER = "X-Trace-Id";

    /** 合法 traceId 格式：8-64 位字母数字 + 连字符。防恶意超长 Header 进日志。 */
    private static final Pattern VALID = Pattern.compile("^[a-zA-Z0-9-]{8,64}$");

    private TraceContext() {}

    /** 取当前线程 MDC 里的 traceId，可能为 null（异步线程未透传时）。 */
    public static String current() {
        return MDC.get(MDC_KEY);
    }

    /**
     * 校验并规范化入站 traceId（来自 Header 或 MQ Header）。
     * 格式不合法返回 null，由调用方决定 fallback 生成。
     */
    public static String normalize(String incoming) {
        if (incoming == null) return null;
        String v = incoming.trim();
        return VALID.matcher(v).matches() ? v : null;
    }

    /** 生成 16 位短 traceId（UUID 去连字符截前 16 位）。 */
    public static String generate() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    public static void set(String traceId) {
        if (traceId != null) {
            MDC.put(MDC_KEY, traceId);
        }
    }

    public static void clear() {
        MDC.remove(MDC_KEY);
    }
}

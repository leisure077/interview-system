package com.leisure.mianshiya.agent;

/**
 * 会话状态机。
 * <pre>
 * CREATED ──用户发首条──► RUNNING ──模型给最终答复──► WAITING_USER
 *                           │                            │
 *                           └──异常/熔断──────────────────┴──► FAILED
 * </pre>
 */
public enum AgentSessionState {

    CREATED,
    RUNNING,
    WAITING_USER,
    FINISHED,
    FAILED,
    CANCELLED
}

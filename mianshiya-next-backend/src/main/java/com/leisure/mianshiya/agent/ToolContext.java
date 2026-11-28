package com.leisure.mianshiya.agent;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.Map;

/**
 * 工具执行上下文：把会话身份与模型生成的入参一起交给工具。
 * <p>
 * 工具据此做权限隔离（只能操作当前 userId 的数据）与入参解析。
 */
@Data
@AllArgsConstructor
public class ToolContext {

    private String sessionId;

    private long userId;

    /** 模型生成的原始入参 JSON 字符串 */
    private String arguments;

    /** 解析后的入参；解析失败时为空 map，工具自己决定是否报错 */
    private Map<String, Object> args;

    /** 当前会话；工具据此读取题目 / 提示级别等上下文 */
    private AgentSession session;
}

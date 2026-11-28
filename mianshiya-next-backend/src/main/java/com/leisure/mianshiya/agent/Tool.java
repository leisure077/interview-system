package com.leisure.mianshiya.agent;

/**
 * Agent 可调用的工具契约。
 * <p>
 * 实现类加 {@code @Component} 即被 {@link ToolRegistry} 自动收集。新增工具 = 新增一个 Bean，
 * Harness 与 MCP 层零改动。未来 MCP 工具也实现同一接口（或由 MCP client 适配），统一编排在 Harness。
 */
public interface Tool {

    /** 工具名，全局唯一，模型据此调用 */
    String name();

    /** 给模型看的功能描述，直接影响模型会不会选它 */
    String description();

    /** 入参 JSON Schema 字符串，告诉模型该传什么 */
    String inputSchema();

    /** 执行工具，返回结果。异常应在内部捕获转成 {@link ToolResult#fail}，避免打断循环 */
    ToolResult execute(ToolContext context);

    /**
     * 该工具对哪些会话类型可见。默认全部；EchoTool 这类测试工具应显式收窄。
     */
    default java.util.Set<AgentSessionType> supportedTypes() {
        return java.util.EnumSet.allOf(AgentSessionType.class);
    }
}

package com.leisure.mianshiya.agent;

import org.springframework.stereotype.Component;

/**
 * 内置回显工具：PoC 用来端到端验证「模型请求工具 → Harness 执行 → 结果回灌」整条链路。
 * 真实业务工具（检索 / 抽题 / 运行代码）在 Phase 1+ 接入。
 */
@Component
public class EchoTool implements Tool {

    @Override
    public String name() {
        return "echo";
    }

    @Override
    public String description() {
        return "回显输入的文本，用于验证工具调用链路是否畅通";
    }

    @Override
    public String inputSchema() {
        return "{\"type\":\"object\",\"properties\":{\"text\":{\"type\":\"string\",\"description\":\"要回显的文本\"}},\"required\":[\"text\"]}";
    }

    @Override
    public java.util.Set<AgentSessionType> supportedTypes() {
        // 仅用于 PoC 联调的测试工具，不暴露给任何业务会话：
        // CHAT 需要纯净的自由对话，SOLVE 用检索/抽题等真实工具，避免模型误调 echo 空转。
        return java.util.EnumSet.noneOf(AgentSessionType.class);
    }

    @Override
    public ToolResult execute(ToolContext context) {
        Object text = context.getArgs().get("text");
        return ToolResult.ok("echo: " + (text == null ? "" : text));
    }
}

package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.ToolDef;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 工具注册中心：收集所有 {@link Tool} Bean，按 name 索引，并把它们转成 provider 需要的
 * {@link ToolDef} 声明。Harness 每轮从这里取「当前可用工具清单」发给模型。
 */
@Component
public class ToolRegistry {

    private final Map<String, Tool> tools;

    public ToolRegistry(List<Tool> toolList) {
        this.tools = new HashMap<>();
        for (Tool tool : toolList) {
            tools.put(tool.name(), tool);
        }
    }

    public Tool get(String name) {
        return tools.get(name);
    }

    public List<ToolDef> listToolDefs() {
        return tools.values().stream()
                .map(t -> new ToolDef(t.name(), t.description(), t.inputSchema()))
                .collect(Collectors.toList());
    }

    /**
     * 按会话类型过滤可用工具：模型只看到当前场景该用的，减少误调用
     */
    public List<ToolDef> listToolDefs(AgentSessionType type) {
        return tools.values().stream()
                .filter(t -> type == null || t.supportedTypes().contains(type))
                .map(t -> new ToolDef(t.name(), t.description(), t.inputSchema()))
                .collect(Collectors.toList());
    }
}

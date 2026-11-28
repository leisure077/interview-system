package com.leisure.mianshiya.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工具声明：告诉模型有哪些工具可用、各自的入参 schema。
 * <p>
 * 由 {@link com.leisure.mianshiya.agent.Tool} 派生，Harness 收集后传给 provider。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ToolDef {

    private String name;

    private String description;

    /**
     * 入参的 JSON Schema 字符串（如 {"type":"object","properties":{...}}）
     */
    private String inputSchema;
}

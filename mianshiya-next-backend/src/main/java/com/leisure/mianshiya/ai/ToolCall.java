package com.leisure.mianshiya.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 模型请求的一次工具调用。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ToolCall {

    /**
     * 调用 id，工具返回结果时原样带回，用于多工具并行时的关联
     */
    private String id;

    /**
     * 工具名
     */
    private String name;

    /**
     * 入参，JSON 字符串（由模型生成，执行方解析）
     */
    private String arguments;
}

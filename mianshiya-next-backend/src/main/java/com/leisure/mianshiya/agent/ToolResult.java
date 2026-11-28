package com.leisure.mianshiya.agent;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工具执行结果。{@code success=false} 时 output 为空、error 描述原因；
 * Harness 会把 error 也作为 observation 喂回模型，让模型有机会自我纠正。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ToolResult {

    private boolean success;

    private String output;

    private String error;

    public static ToolResult ok(String output) {
        return new ToolResult(true, output, null);
    }

    public static ToolResult fail(String error) {
        return new ToolResult(false, "", error);
    }
}

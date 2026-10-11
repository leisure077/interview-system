package com.leisure.mianshiya.ai;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 一次生成请求的提示词。
 */
@Data
@AllArgsConstructor
public class AiPrompt {

    /**
     * 角色与约束
     */
    private String system;

    /**
     * 题面与参考题解
     */
    private String user;
}

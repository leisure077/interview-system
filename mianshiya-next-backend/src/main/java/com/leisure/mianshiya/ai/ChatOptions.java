package com.leisure.mianshiya.ai;

import lombok.Builder;
import lombok.Data;

/**
 * 一次 chat 调用的可选参数。留空时 provider 用各自默认值。
 */
@Data
@Builder
public class ChatOptions {

    private Integer maxTokens;

    private Double temperature;
}

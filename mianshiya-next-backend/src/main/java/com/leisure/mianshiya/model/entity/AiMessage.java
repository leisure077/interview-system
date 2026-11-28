package com.leisure.mianshiya.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI 会话消息
 *
 * @TableName ai_message
 */
@TableName(value = "ai_message")
@Data
public class AiMessage implements Serializable {

    /**
     * id
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 会话 id
     */
    private String sessionId;

    /**
     * 会话内顺序号
     */
    private Integer seq;

    /**
     * USER/ASSISTANT/SYSTEM/TOOL
     */
    private String role;

    /**
     * 消息正文
     */
    private String content;

    /**
     * assistant 请求的工具调用列表（json）
     */
    private String toolCalls;

    /**
     * tool 消息对应的调用 id
     */
    private String toolCallId;

    /**
     * tool 消息的工具名
     */
    private String name;

    /**
     * 该条消息 token 数
     */
    private Integer tokens;

    /**
     * 客户端消息 id（幂等）
     */
    private String clientMsgId;

    /**
     * 消息状态：STREAMING/DONE/FAILED
     */
    private String status;

    /**
     * 创建时间
     */
    private Date createTime;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}

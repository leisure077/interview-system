package com.leisure.mianshiya.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI 会话
 *
 * @TableName ai_session
 */
@TableName(value = "ai_session")
@Data
public class AiSession implements Serializable {

    /**
     * 会话 id
     */
    @TableId(type = IdType.INPUT)
    private String id;

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 会话类型：SOLVE/INTERVIEW/CHAT
     */
    private String type;

    /**
     * 关联题目 id
     */
    private Long questionId;

    /**
     * 会话状态
     */
    private String state;

    /**
     * 会话标题
     */
    private String title;

    /**
     * 提示级别：0 只提示 ~ 3 直接看讲解
     */
    private Integer hintLevel;

    /**
     * 生成方（mock/ark 等）
     */
    private String provider;

    /**
     * 模型编码
     */
    private String modelCode;

    /**
     * 提示词版本
     */
    private String promptVersion;

    /**
     * 会话配置快照（json）
     */
    private String configJson;

    /**
     * 长会话早期历史摘要（json：{"upTo": 已覆盖消息数, "text": 摘要}），由 ContextSummarizer 写入
     */
    private String historySummary;

    /**
     * 累计输入 token
     */
    private Integer totalInputTokens;

    /**
     * 累计输出 token
     */
    private Integer totalOutputTokens;

    /**
     * 消息条数
     */
    private Integer messageCount;

    /**
     * 最近一轮执行步数
     */
    private Integer stepCount;

    /**
     * 最近消息时间
     */
    private Date lastMessageAt;

    /**
     * 最近一次失败原因
     */
    private String lastError;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 是否删除
     */
    @TableLogic
    private Integer isDelete;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}

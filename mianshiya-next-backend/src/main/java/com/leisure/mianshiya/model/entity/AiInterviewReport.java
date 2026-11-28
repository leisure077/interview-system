package com.leisure.mianshiya.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI 面试评估报告
 *
 * @TableName ai_interview_report
 */
@TableName(value = "ai_interview_report")
@Data
public class AiInterviewReport implements Serializable {

    /**
     * id
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 面试会话 id（ai_session.id）
     */
    private String sessionId;

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 面试岗位
     */
    private String position;

    /**
     * 面试题目 id 列表（json 数组）
     */
    private String questionIds;

    /**
     * 题目数量
     */
    private Integer questionCount;

    /**
     * 综合分（0-100，从报告解析，允许为空）
     */
    private Integer score;

    /**
     * 面试评估报告（Markdown）
     */
    private String reportContent;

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
     * 生成报告输入 token
     */
    private Integer inputTokens;

    /**
     * 生成报告输出 token
     */
    private Integer outputTokens;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}

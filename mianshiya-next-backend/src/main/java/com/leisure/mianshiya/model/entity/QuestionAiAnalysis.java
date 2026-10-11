package com.leisure.mianshiya.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 题目 AI 讲解
 *
 * @TableName question_ai_analysis
 */
@TableName(value = "question_ai_analysis")
@Data
public class QuestionAiAnalysis implements Serializable {

    /**
     * id
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 题目 id
     */
    private Long questionId;

    /**
     * 提示词版本，改版即视为另一份结果
     */
    private String promptVersion;

    /**
     * 生成方（mock / ark 等）
     */
    private String provider;

    /**
     * 模型编码，用于追溯是哪版模型生成的
     */
    private String modelCode;

    /**
     * 生成的讲解正文（Markdown）
     */
    private String content;

    /**
     * 输入 token 数（mock provider 为估算值）
     */
    private Integer inputTokens;

    /**
     * 输出 token 数（mock provider 为估算值）
     */
    private Integer outputTokens;

    /**
     * 生成耗时（毫秒）
     */
    private Long costMs;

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

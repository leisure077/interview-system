package com.leisure.mianshiya.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI 陪练记录
 *
 * @TableName ai_solve_record
 */
@TableName(value = "ai_solve_record")
@Data
public class AiSolveRecord implements Serializable {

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
     * 用户 id
     */
    private Long userId;

    /**
     * 题目 id
     */
    private Long questionId;

    /**
     * 结束时的提示级别
     */
    private Integer hintLevel;

    /**
     * 是否解决
     */
    private Integer solved;

    /**
     * 提示次数
     */
    private Integer hintCount;

    /**
     * 陪练耗时（毫秒）
     */
    private Long timeSpentMs;

    /**
     * AI 陪练小结
     */
    private String aiReview;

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

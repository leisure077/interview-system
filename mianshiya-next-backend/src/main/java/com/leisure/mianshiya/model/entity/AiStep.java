package com.leisure.mianshiya.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI 会话步骤
 *
 * @TableName ai_step
 */
@TableName(value = "ai_step")
@Data
public class AiStep implements Serializable {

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
     * 步骤序号
     */
    private Integer seq;

    /**
     * MODEL/TOOL_CALL/TOOL_RESULT
     */
    private String kind;

    /**
     * 工具名
     */
    private String toolName;

    /**
     * 步骤内容摘要
     */
    private String content;

    /**
     * 耗时（毫秒）
     */
    private Long costMs;

    /**
     * 创建时间
     */
    private Date createTime;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}

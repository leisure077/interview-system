package com.leisure.mianshiya.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * ES 同步水位线
 *
 * @TableName es_sync_watermark
 */
@TableName(value = "es_sync_watermark")
@Data
public class EsSyncWatermark implements Serializable {

    /**
     * 同步任务名（唯一）
     */
    @TableId(type = IdType.INPUT)
    private String jobName;

    /**
     * 已同步到的最大 updateTime
     */
    private Date watermarkTime;

    /**
     * watermarkTime 相同的记录中，已同步到的最大 id
     */
    private Long watermarkId;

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

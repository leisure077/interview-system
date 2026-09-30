package com.leisure.mianshiya.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leisure.mianshiya.model.entity.EsSyncWatermark;
import java.util.Date;
import org.apache.ibatis.annotations.Param;

/**
 * @description 针对表【es_sync_watermark(ES 同步水位线)】的数据库操作Mapper
 * @Entity com.leisure.mianshiya.model.entity.EsSyncWatermark
 */
public interface EsSyncWatermarkMapper extends BaseMapper<EsSyncWatermark> {

    /**
     * 首次运行时初始化水位线，起点取数据库时间（而非应用时间，避免时钟偏差）
     *
     * @param jobName    任务名
     * @param lagSeconds 同步安全延迟（秒）
     * @return 插入行数，已存在则为 0
     */
    int insertIfAbsent(@Param("jobName") String jobName, @Param("lagSeconds") long lagSeconds);

    /**
     * CAS 推进水位线，只允许前移；须在 ES 写入成功后调用，失败则下轮重放
     */
    int advanceWatermark(@Param("jobName") String jobName,
                         @Param("watermarkTime") Date watermarkTime,
                         @Param("watermarkId") Long watermarkId);
}

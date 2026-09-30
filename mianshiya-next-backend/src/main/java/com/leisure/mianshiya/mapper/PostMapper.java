package com.leisure.mianshiya.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leisure.mianshiya.model.entity.Post;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/**
 * 帖子数据库操作
 *
 
 */
public interface PostMapper extends BaseMapper<Post> {

    /**
     * 按水位线 (updateTime, id) 向后取一批帖子（含已删除），上界为 DB NOW() 减去安全延迟
     */
    List<Post> listPostAfterWatermark(@Param("wmTime") Date wmTime,
                                      @Param("wmId") Long wmId,
                                      @Param("lagSeconds") long lagSeconds,
                                      @Param("limit") int limit);

}





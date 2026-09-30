package com.leisure.mianshiya.mapper;

import com.leisure.mianshiya.model.entity.Question;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;

/**
* @author 李鱼皮
* @description 针对表【question(题目)】的数据库操作Mapper
* @createDate 2024-08-24 21:46:47
* @Entity com.leisure.mianshiya.model.entity.Question
*/
public interface QuestionMapper extends BaseMapper<Question> {

    /**
     * 按水位线 (updateTime, id) 向后取一批题目（含已删除），上界为 DB NOW() 减去安全延迟
     */
    @Select("select * from question " +
            "where (updateTime > #{wmTime} or (updateTime = #{wmTime} and id > #{wmId})) " +
            "  and updateTime <= DATE_SUB(NOW(), INTERVAL #{lagSeconds} SECOND) " +
            "order by updateTime, id " +
            "limit #{limit}")
    List<Question> listQuestionAfterWatermark(@Param("wmTime") Date wmTime,
                                              @Param("wmId") Long wmId,
                                              @Param("lagSeconds") long lagSeconds,
                                              @Param("limit") int limit);

    /**
     * 按 id 查题目，绕过逻辑删除过滤，保证被删题目也能同步 isDelete 到 ES
     */
    @Select("select * from question where id = #{id}")
    Question getQuestionByIdWithDelete(@Param("id") Long id);

    /**
     * 按 id 升序取一批题目的版本信息（含已删除），对账任务以此为准。
     * 只取比对用到的字段，避免把 content/answer 大字段整表拉一遍
     */
    @Select("select id, updateTime, isDelete from question where id > #{lastId} order by id limit #{limit}")
    List<Question> listQuestionVersionAfterId(@Param("lastId") long lastId, @Param("limit") int limit);

}

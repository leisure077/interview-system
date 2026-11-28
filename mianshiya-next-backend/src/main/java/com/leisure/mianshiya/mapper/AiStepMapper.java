package com.leisure.mianshiya.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leisure.mianshiya.model.entity.AiStep;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * AI 会话步骤 Mapper
 */
public interface AiStepMapper extends BaseMapper<AiStep> {

    /**
     * 按 (sessionId, seq) 幂等写入步骤
     */
    @Insert("insert into ai_step (sessionId, seq, kind, toolName, content, costMs)"
            + " values (#{s.sessionId}, #{s.seq}, #{s.kind}, #{s.toolName}, #{s.content}, #{s.costMs})"
            + " on duplicate key update kind = values(kind), toolName = values(toolName),"
            + " content = values(content), costMs = values(costMs)")
    int upsert(@Param("s") AiStep step);
}

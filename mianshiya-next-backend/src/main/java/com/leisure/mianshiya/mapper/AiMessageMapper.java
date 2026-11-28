package com.leisure.mianshiya.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leisure.mianshiya.model.entity.AiMessage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * AI 会话消息 Mapper
 */
public interface AiMessageMapper extends BaseMapper<AiMessage> {

    /**
     * 按 (sessionId, seq) 幂等写入：重复 save 时更新正文与状态，不产生新行
     */
    @Insert("insert into ai_message (sessionId, seq, role, content, toolCalls, toolCallId, name, tokens, clientMsgId, status)"
            + " values (#{m.sessionId}, #{m.seq}, #{m.role}, #{m.content}, #{m.toolCalls}, #{m.toolCallId},"
            + " #{m.name}, #{m.tokens}, #{m.clientMsgId}, #{m.status})"
            + " on duplicate key update content = values(content), toolCalls = values(toolCalls),"
            + " toolCallId = values(toolCallId), name = values(name), tokens = values(tokens),"
            + " status = values(status)")
    int upsert(@Param("m") AiMessage message);

    /**
     * 批量取每个会话最后一条对话消息（只取 USER/ASSISTANT），供历史列表展示内容预览
     */
    @Select("<script>"
            + "select m.sessionId, m.seq, m.role, m.content from ai_message m join ("
            + "  select sessionId, max(seq) as seq from ai_message"
            + "  where role in ('USER','ASSISTANT')"
            + "  and sessionId in <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "  group by sessionId"
            + ") t on m.sessionId = t.sessionId and m.seq = t.seq"
            + "</script>")
    List<AiMessage> selectLastDialogMessages(@Param("ids") List<String> ids);
}

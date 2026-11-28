package com.leisure.mianshiya.agent;

import cn.hutool.core.util.StrUtil;
import com.leisure.mianshiya.agent.rag.RagHit;
import com.leisure.mianshiya.agent.rag.RagRetrievalService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * RAG 检索工具：返回相似题解与知识点片段，附来源题目，供模型在回答里标注引用。
 * 检索失败时返回空结果而不是抛错，保证对话不中断。
 * <p>
 * ES 未部署时 ragRetrievalService 为 null，execute 内部判空返回空结果，Tool 仍可被装配，
 * 模型拿到空检索结果会退化为"直接解题"，不影响对话主链路。
 */
@Component
public class RetrieveKnowledgeTool implements Tool {

    private static final int MAX_SNIPPET_LENGTH = 400;

    @Autowired(required = false)
    private RagRetrievalService ragRetrievalService;

    @Override
    public String name() {
        return "retrieve_knowledge";
    }

    @Override
    public String description() {
        return "从题库检索与问题相关的题解与知识点片段。需要参考资料或相似题时使用。返回带题目来源的片段。";
    }

    @Override
    public String inputSchema() {
        return "{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\",\"description\":\"检索问题或关键词\"}},\"required\":[\"query\"]}";
    }

    @Override
    public Set<AgentSessionType> supportedTypes() {
        return java.util.EnumSet.of(AgentSessionType.SOLVE);
    }

    @Override
    public ToolResult execute(ToolContext context) {
        Object queryArg = context.getArgs().get("query");
        String query = queryArg == null ? "" : String.valueOf(queryArg);
        if (StrUtil.isBlank(query)) {
            return ToolResult.fail("query 不能为空");
        }
        Long currentQuestionId = context.getSession() == null ? null : context.getSession().getQuestionId();
        List<RagHit> hits = ragRetrievalService.search(query, currentQuestionId);
        if (hits.isEmpty()) {
            return ToolResult.ok("未检索到相关题库片段。请基于题目本身与通用知识继续引导。");
        }
        StringBuilder sb = new StringBuilder("检索到 ").append(hits.size()).append(" 条相关片段：\n");
        for (RagHit hit : hits) {
            sb.append("- ").append(hit.isCurrentQuestion() ? "【本题】" : "")
                    .append("题目 ").append(hit.getQuestionId())
                    .append("《").append(StrUtil.nullToEmpty(hit.getTitle())).append("》")
                    .append("（").append(hit.getChunkType()).append("）：")
                    .append(StrUtil.maxLength(hit.getChunkText(), MAX_SNIPPET_LENGTH))
                    .append('\n');
        }
        return ToolResult.ok(sb.toString());
    }
}

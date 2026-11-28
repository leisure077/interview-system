package com.leisure.mianshiya.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.leisure.mianshiya.agent.rag.RagHit;
import com.leisure.mianshiya.agent.rag.RagRetrievalService;
import com.leisure.mianshiya.common.BaseResponse;
import com.leisure.mianshiya.common.ResultUtils;
import com.leisure.mianshiya.constant.UserConstant;
import com.leisure.mianshiya.model.dto.rag.RagSearchDebugRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

/**
 * RAG 检索调试端点（仅管理员）。
 * <p>
 * 不经过模型，直接暴露混合检索的 top 结果，供评测回归集（Recall@5 / MRR）与
 * 检索质量排查使用。生产语义上属于诊断接口，与管理端同权限级别。
 */
@RestController
@RequestMapping("/rag")
public class RagDebugController {

    /**
     * 引用摘录截断长度，避免把整段切片塞进评测响应
     */
    private static final int EXCERPT_LIMIT = 120;

    @Resource
    private RagRetrievalService ragRetrievalService;

    @PostMapping("/debug/search")
    @SaCheckRole(UserConstant.ADMIN_ROLE)
    public BaseResponse<List<Map<String, Object>>> debugSearch(
            @RequestBody RagSearchDebugRequest request) {
        List<RagHit> hits = ragRetrievalService.search(request.getQuery(), request.getExcludeQuestionId());
        List<Map<String, Object>> result = new ArrayList<>();
        for (RagHit hit : hits) {
            Map<String, Object> slim = new LinkedHashMap<>();
            slim.put("questionId", hit.getQuestionId());
            slim.put("title", hit.getTitle());
            slim.put("chunkType", hit.getChunkType());
            slim.put("excerpt", StringUtils.abbreviate(
                    StringUtils.trimToEmpty(hit.getChunkText()), EXCERPT_LIMIT));
            slim.put("score", hit.getScore());
            slim.put("currentQuestion", hit.isCurrentQuestion());
            result.add(slim);
        }
        return ResultUtils.success(result);
    }
}

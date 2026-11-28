package com.leisure.mianshiya.controller;

import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.leisure.mianshiya.agent.AgentChatRequest;
import com.leisure.mianshiya.agent.AgentCreateRequest;
import com.leisure.mianshiya.agent.AgentEventListener;
import com.leisure.mianshiya.agent.AgentService;
import com.leisure.mianshiya.agent.AgentSession;
import com.leisure.mianshiya.agent.AgentSessionType;
import com.leisure.mianshiya.agent.AgentSessionVO;
import com.leisure.mianshiya.agent.AgentStep;
import com.leisure.mianshiya.agent.AgentStopService;
import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.ai.AiStreamChunker;
import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatRole;
import com.leisure.mianshiya.common.BaseResponse;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.common.ResultUtils;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.model.entity.User;
import com.leisure.mianshiya.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Agent 对话接口：会话生命周期 + POST SSE 流式对话。
 * <p>
 * 传输选型：POST + {@link SseEmitter} + 前端 fetch ReadableStream。不用 EventSource：
 * 它只支持 GET 且会自动重连，对话消息重连会重复生成、重复扣额度。
 * <p>
 * 事件：meta / step / delta / done / failed / quota_warning / ping。
 * 生成在 {@code aiStreamExecutor} 上执行，不占 Tomcat 线程；客户端断开只停止推送，
 * 不会中止后端生成（额度已经花了，把结果落库更重要）。
 */
@RestController
@RequestMapping("/agent")
@Slf4j
public class AgentController {

    private static final long STREAM_TIMEOUT_MILLIS = 180_000L;

    private static final int MAX_CONTENT_LENGTH = 4000;

    private static final long PING_INTERVAL_SECONDS = 15L;

    private static final ScheduledExecutorService PING_SCHEDULER = Executors.newScheduledThreadPool(1, r -> {
        Thread thread = new Thread(r, "agent-sse-ping");
        thread.setDaemon(true);
        return thread;
    });

    @Resource
    private AgentService agentService;

    @Resource
    private AgentStopService agentStopService;

    @Resource
    private com.leisure.mianshiya.agent.AiQuotaService aiQuotaService;

    @Resource
    private UserService userService;

    @Resource
    @Qualifier("aiStreamExecutor")
    private ThreadPoolTaskExecutor aiStreamExecutor;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.leisure.mianshiya.agent.rag.RagRetrievalService ragRetrievalService;

    @PostMapping("/session")
    public BaseResponse<Map<String, String>> createSession(@RequestBody AgentCreateRequest request,
                                                           HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        ThrowUtils.throwIf(request == null, ErrorCode.PARAMS_ERROR, "请求参数为空");
        AgentSessionType type = request.getType() == null ? AgentSessionType.SOLVE : request.getType();
        ThrowUtils.throwIf(type != AgentSessionType.SOLVE && type != AgentSessionType.CHAT
                        && type != AgentSessionType.BANK,
                ErrorCode.PARAMS_ERROR, "不支持的会话类型");
        int hintLevel = request.getHintLevel() == null ? 0 : request.getHintLevel();
        ThrowUtils.throwIf(hintLevel < 0 || hintLevel > 3, ErrorCode.PARAMS_ERROR, "提示级别非法");
        AgentSession session = agentService.createSession(loginUser.getId(), type, request.getTitle(),
                request.getQuestionId(), hintLevel);
        return ResultUtils.success(Collections.singletonMap("id", session.getId()));
    }

    @GetMapping("/session/{id}")
    public BaseResponse<AgentSessionVO> getSession(@PathVariable String id, HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        AgentSession session = agentService.getOwnedSession(loginUser.getId(), id);
        return ResultUtils.success(AgentSessionVO.objToVo(session, agentService.listMessages(id),
                agentService.listSteps(id)));
    }

    @GetMapping("/sessions")
    public BaseResponse<Page<AgentSessionVO>> listSessions(@RequestParam(defaultValue = "1") long current,
                                                           @RequestParam(defaultValue = "10") long pageSize,
                                                           @RequestParam(required = false) String type,
                                                           HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        ThrowUtils.throwIf(current < 1 || pageSize < 1 || pageSize > 50,
                ErrorCode.PARAMS_ERROR, "分页参数非法");
        AgentSessionType sessionType = StringUtils.isBlank(type) ? null : parseType(type);
        List<AgentSession> records = agentService.listSessions(loginUser.getId(), sessionType, current, pageSize);
        long total = agentService.countSessions(loginUser.getId(), sessionType);
        Page<AgentSessionVO> page = new Page<>(current, pageSize, total);
        List<AgentSessionVO> voRecords = records.stream()
                .map(session -> AgentSessionVO.objToVo(session, null, null))
                .collect(java.util.stream.Collectors.toList());
        // 补一条「最后聊了什么」的预览，历史页才能看出内容而不是只有类型
        List<String> ids = voRecords.stream().map(AgentSessionVO::getId).collect(java.util.stream.Collectors.toList());
        Map<String, String> previews = agentService.lastMessagePreviews(ids);
        voRecords.forEach(vo -> vo.setPreview(previews.get(vo.getId())));
        page.setRecords(voRecords);
        return ResultUtils.success(page);
    }

    @PostMapping(value = "/session/{id}/message", produces = "text/event-stream;charset=UTF-8")
    public SseEmitter sendMessage(@PathVariable String id,
                                  @RequestBody AgentChatRequest request,
                                  HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        ThrowUtils.throwIf(request == null || StringUtils.isBlank(request.getContent()),
                ErrorCode.PARAMS_ERROR, "消息内容不能为空");
        ThrowUtils.throwIf(request.getContent().length() > MAX_CONTENT_LENGTH,
                ErrorCode.PARAMS_ERROR, "消息内容过长");
        if (request.getHintLevel() != null) {
            ThrowUtils.throwIf(request.getHintLevel() < 0 || request.getHintLevel() > 3,
                    ErrorCode.PARAMS_ERROR, "提示级别非法");
        }
        AgentSession session = agentService.getOwnedSession(loginUser.getId(), id);
        checkFlow(loginUser.getId());
        String traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String clientMsgId = StringUtils.isBlank(request.getClientMsgId())
                ? UUID.randomUUID().toString() : request.getClientMsgId();

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
        AtomicBoolean clientGone = new AtomicBoolean(false);
        AtomicBoolean failed = new AtomicBoolean(false);
        AtomicBoolean doneSent = new AtomicBoolean(false);
        // 本轮预检索命中：早于模型首次调用产生，done meta 组装引用来源用
        java.util.concurrent.atomic.AtomicReference<List<com.leisure.mianshiya.agent.rag.RagHit>> ragHitsRef =
                new java.util.concurrent.atomic.AtomicReference<>(Collections.emptyList());
        ScheduledFuture<?> ping = PING_SCHEDULER.scheduleAtFixedRate(
                () -> sendQuietly(emitter, clientGone, "ping", "{}"),
                PING_INTERVAL_SECONDS, PING_INTERVAL_SECONDS, TimeUnit.SECONDS);
        emitter.onTimeout(emitter::complete);
        emitter.onCompletion(() -> ping.cancel(true));

        ChatMessage existing = agentService.findUserMessage(id, clientMsgId);
        aiStreamExecutor.execute(() -> {
            try {
                if (existing != null) {
                    replayExisting(id, existing, session, emitter, clientGone, doneSent);
                    return;
                }
                if (!aiQuotaService.tryConsumeTurn(loginUser.getId())) {
                    sendQuietly(emitter, clientGone, "quota_warning", JSON.toJSONString(
                            failPayload("今日 AI 对话次数已用完，请明天再试", "QUOTA_EXCEEDED")));
                    doneSent.set(true);
                    return;
                }
                agentService.updateHintLevel(session, request.getHintLevel());
                ChatMessage userMessage = ChatMessage.builder()
                        .role(ChatRole.USER)
                        .content(request.getContent())
                        .clientMsgId(clientMsgId)
                        .status("DONE")
                        .build();
                sendQuietly(emitter, clientGone, "meta", JSON.toJSONString(metaPayload(
                        id, traceId, userMessage.getSeq())));
                long start = System.currentTimeMillis();
                AiReply reply = agentService.chat(loginUser.getId(), id,
                        userMessage, new SseListener(id, emitter, clientGone, failed, doneSent, traceId, ragHitsRef));
                if (!failed.get()) {
                    // done 统一由外层发送：需要回查最新会话，拿到最终助手消息 seq 与 token 汇总
                    AgentSession latest = agentService.getSession(id);
                    aiQuotaService.addTokens(loginUser.getId(),
                            (long) reply.getInputTokens() + reply.getOutputTokens());
                    sendQuietly(emitter, clientGone, "done",
                            JSON.toJSONString(donePayload(reply, id, latest,
                                    System.currentTimeMillis() - start, ragHitsRef.get())));
                    doneSent.set(true);
                }
            } catch (Throwable ex) {
                log.warn("会话 {} 对话执行异常", id, ex);
                if (!failed.get() && !doneSent.get()) {
                    sendQuietly(emitter, clientGone, "failed", JSON.toJSONString(
                            failPayload("对话执行失败，请稍后重试", "AGENT_ERROR")));
                }
            } finally {
                ping.cancel(true);
                try {
                    emitter.complete();
                } catch (Exception ignore) {
                    // 客户端已断开时 complete 可能抛异常，忽略
                }
            }
        });
        return emitter;
    }

    /**
     * 重复 clientMsgId：回放已有助手答复，不重复生成、不重复扣费
     */
    private void replayExisting(String sessionId, ChatMessage existing, AgentSession session,
                                SseEmitter emitter, AtomicBoolean clientGone, AtomicBoolean doneSent) {
        List<ChatMessage> messages = agentService.listMessages(sessionId);
        ChatMessage lastAnswer = messages.stream()
                .filter(m -> m.getRole() == ChatRole.ASSISTANT)
                .filter(m -> m.getSeq() != null && existing.getSeq() != null && m.getSeq() > existing.getSeq())
                .reduce((first, second) -> second)
                .orElse(null);
        if (lastAnswer == null) {
            sendQuietly(emitter, clientGone, "failed", JSON.toJSONString(
                    failPayload("该消息正在生成中，请稍后查看", "DUPLICATE")));
            return;
        }
        sendQuietly(emitter, clientGone, "meta", JSON.toJSONString(metaPayload(sessionId, null, lastAnswer.getSeq())));
        AiStreamChunker.forEach(lastAnswer.getContent(),
                delta -> sendQuietly(emitter, clientGone, "delta",
                        JSON.toJSONString(Collections.singletonMap("delta", delta))));
        Map<String, Object> done = new LinkedHashMap<>();
        done.put("messageId", lastAnswer.getSeq());
        done.put("provider", session.getProvider());
        done.put("modelCode", session.getModelCode());
        done.put("inputTokens", 0);
        done.put("outputTokens", 0);
        done.put("costMs", 0);
        done.put("replayed", true);
        sendQuietly(emitter, clientGone, "done", JSON.toJSONString(done));
        doneSent.set(true);
    }

    @GetMapping("/quota")
    public BaseResponse<com.leisure.mianshiya.agent.AiQuotaService.QuotaStatus> quota(HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        return ResultUtils.success(aiQuotaService.getStatus(loginUser.getId()));
    }

    @PostMapping("/session/{id}/finish")
    public BaseResponse<Map<String, Object>> finish(@PathVariable String id,
                                                    @RequestBody(required = false) Map<String, Object> body,
                                                    HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        Boolean solved = body == null ? null : Boolean.valueOf(String.valueOf(body.get("solved")));
        Long timeSpentMs = body == null || body.get("timeSpentMs") == null
                ? null : Long.valueOf(String.valueOf(body.get("timeSpentMs")));
        com.leisure.mianshiya.model.entity.AiSolveRecord record =
                agentService.finishSession(loginUser.getId(), id, solved, timeSpentMs);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", id);
        result.put("review", record.getAiReview());
        return ResultUtils.success(result);
    }

    @GetMapping("/rag/search")
    public BaseResponse<List<com.leisure.mianshiya.agent.rag.RagHit>> ragSearch(
            @RequestParam("q") String query,
            @RequestParam(required = false) Long excludeQuestionId,
            HttpServletRequest httpRequest) {
        userService.getLoginUser(httpRequest);
        ThrowUtils.throwIf(StringUtils.isBlank(query), ErrorCode.PARAMS_ERROR, "检索词不能为空");
        if (ragRetrievalService == null) {
            // ES 未部署，RAG 暂不可用
            return ResultUtils.success(java.util.Collections.emptyList());
        }
        return ResultUtils.success(ragRetrievalService.search(query, excludeQuestionId));
    }

    /**
     * 按登录用户做热点参数限流：计数后立即 exit，Entry 不代表整段 SSE 的生命周期
     */
    private void checkFlow(long userId) {
        com.alibaba.csp.sentinel.Entry entry = null;
        try {
            entry = com.alibaba.csp.sentinel.SphU.entry(
                    com.leisure.mianshiya.sentinel.SentinelConstant.agentChat,
                    com.alibaba.csp.sentinel.EntryType.IN, 1, userId);
        } catch (com.alibaba.csp.sentinel.slots.block.BlockException e) {
            throw new com.leisure.mianshiya.exception.BusinessException(
                    ErrorCode.FORBIDDEN_ERROR, "对话太频繁，请稍后再试");
        } finally {
            if (entry != null) {
                entry.exit();
            }
        }
    }

    @PostMapping("/session/{id}/stop")
    public BaseResponse<Boolean> stop(@PathVariable String id, HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        agentService.getOwnedSession(loginUser.getId(), id);
        agentStopService.stop(id);
        return ResultUtils.success(true);
    }

    @DeleteMapping("/session/{id}")
    public BaseResponse<Boolean> deleteSession(@PathVariable String id, HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        agentService.deleteSession(loginUser.getId(), id);
        return ResultUtils.success(true);
    }

    private static AgentSessionType parseType(String type) {
        try {
            return AgentSessionType.valueOf(type.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new com.leisure.mianshiya.exception.BusinessException(ErrorCode.PARAMS_ERROR, "会话类型非法");
        }
    }

    private static Map<String, Object> metaPayload(String sessionId, String traceId, Integer messageId) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("sessionId", sessionId);
        meta.put("messageId", messageId);
        meta.put("traceId", traceId);
        return meta;
    }

    private static Map<String, Object> donePayload(AiReply reply, String sessionId, AgentSession session,
                                                   long costMs,
                                                   List<com.leisure.mianshiya.agent.rag.RagHit> ragHits) {
        Map<String, Object> done = new LinkedHashMap<>();
        done.put("messageId", lastAssistantSeq(session));
        done.put("provider", session.getProvider());
        done.put("modelCode", session.getModelCode());
        done.put("inputTokens", reply == null ? 0 : reply.getInputTokens());
        done.put("outputTokens", reply == null ? 0 : reply.getOutputTokens());
        done.put("costMs", costMs);
        // 引用来源（预检索命中）：前端渲染「参考来源」卡片，运营侧也可统计检索质量
        done.put("ragHits", slimRagHits(ragHits));
        return done;
    }

    private static List<Map<String, Object>> slimRagHits(List<com.leisure.mianshiya.agent.rag.RagHit> hits) {
        List<Map<String, Object>> result = new java.util.ArrayList<>();
        if (hits == null) {
            return result;
        }
        for (com.leisure.mianshiya.agent.rag.RagHit hit : hits) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("questionId", hit.getQuestionId());
            item.put("title", hit.getTitle());
            item.put("chunkType", hit.getChunkType());
            item.put("currentQuestion", hit.isCurrentQuestion());
            result.add(item);
        }
        return result;
    }

    private static Integer lastAssistantSeq(AgentSession session) {
        if (session == null) {
            return null;
        }
        List<ChatMessage> messages = session.snapshotMessages();
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i).getRole() == ChatRole.ASSISTANT) {
                return messages.get(i).getSeq();
            }
        }
        return null;
    }

    private static Map<String, Object> failPayload(String message, String code) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", message);
        payload.put("code", code);
        return payload;
    }

    /**
     * 把 Harness 事件转成 SSE 推给前端，并顺手把步骤落库（断线后仍能回放）。
     */
    private class SseListener implements AgentEventListener {

        private final String sessionId;
        private final SseEmitter emitter;
        private final AtomicBoolean clientGone;
        private final AtomicBoolean failed;
        private final AtomicBoolean doneSent;
        private final String traceId;
        private final java.util.concurrent.atomic.AtomicReference<List<com.leisure.mianshiya.agent.rag.RagHit>> ragHitsRef;

        SseListener(String sessionId, SseEmitter emitter, AtomicBoolean clientGone,
                    AtomicBoolean failed, AtomicBoolean doneSent, String traceId,
                    java.util.concurrent.atomic.AtomicReference<List<com.leisure.mianshiya.agent.rag.RagHit>> ragHitsRef) {
            this.sessionId = sessionId;
            this.emitter = emitter;
            this.clientGone = clientGone;
            this.failed = failed;
            this.doneSent = doneSent;
            this.traceId = traceId;
            this.ragHitsRef = ragHitsRef;
        }

        @Override
        public void onRagHits(java.util.List<com.leisure.mianshiya.agent.rag.RagHit> hits) {
            ragHitsRef.set(hits == null ? Collections.emptyList() : hits);
            // 预检索先于模型响应到达：前端可即时展示「正在参考 N 条题库片段」
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("ragHits", slimRagHits(hits));
            sendQuietly(emitter, clientGone, "rag", JSON.toJSONString(payload));
        }

        @Override
        public void onStep(AgentStep step) {
            sendQuietly(emitter, clientGone, "step", JSON.toJSONString(step));
            try {
                agentService.appendStep(sessionId, step);
            } catch (Exception e) {
                log.warn("步骤落库失败（不影响对话）：{}", e.getMessage());
            }
        }

        @Override
        public void onAnswerDelta(String delta) {
            sendQuietly(emitter, clientGone, "delta", JSON.toJSONString(Collections.singletonMap("delta", delta)));
        }

        @Override
        public void onError(String message) {
            failed.set(true);
            sendQuietly(emitter, clientGone, "failed", JSON.toJSONString(failPayload(message, "AGENT_ERROR")));
        }

        @Override
        public void onDone(AiReply reply) {
            // done 由外层统一发送（需要最新会话信息），这里不做推送
        }
    }

    private static void sendQuietly(SseEmitter emitter, AtomicBoolean clientGone, String event, String jsonData) {
        if (clientGone.get()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name(event).data(jsonData));
        } catch (IOException | IllegalStateException e) {
            clientGone.set(true);
            log.info("Agent SSE 连接已断开，停止推送：{}", e.getMessage());
        }
    }
}

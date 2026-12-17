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
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.service.QuestionService;
import com.leisure.mianshiya.service.UserService;
import com.leisure.mianshiya.config.TraceContext;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /** 同类题卡片单轮最多下发数量 */
    private static final int MAX_QUESTION_CARDS = 3;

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
    private QuestionService questionService;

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
        // traceId 优先复用 TraceIdFilter 注入 MDC 的值，保证 HTTP 入口 → SSE → Agent → 工具 → 数据库全链路串起来
        // Filter 未生效是 bug（如直接 new 测试 Controller），fallback 生成但打 warn 让问题可观测
        String mdcTraceId = TraceContext.current();
        if (mdcTraceId == null) {
            log.warn("TraceIdFilter 未生效，Controller 兜底生成 traceId — 请确认请求经过 Filter 链");
            mdcTraceId = TraceContext.generate();
            TraceContext.set(mdcTraceId);
        }
        final String traceId = mdcTraceId; // lambda 捕获需要 effectively final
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
                    // 同类题卡片：以结构化 JSON 下发（MessageType=QuestionCard），前端禁止从文本正则解析
                    if (session.getType() == AgentSessionType.SOLVE
                            && wantsSimilarQuestion(request.getContent())) {
                        List<Map<String, Object>> cards = buildQuestionCards(ragHitsRef.get(), session.getQuestionId());
                        if (!cards.isEmpty()) {
                            Map<String, Object> cardPayload = new LinkedHashMap<>();
                            cardPayload.put("cards", cards);
                            sendQuietly(emitter, clientGone, "question_card", JSON.toJSONString(cardPayload));
                        }
                    }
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

    /** 用户是否在要同类题（后端判定意图，不依赖前端解析文本） */
    private static boolean wantsSimilarQuestion(String content) {
        if (StringUtils.isBlank(content)) {
            return false;
        }
        String[] keywords = {"同类题", "相似题", "类似题", "再来一题", "练练", "推荐一道", "推荐题", "换一道"};
        for (String keyword : keywords) {
            if (content.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 用本轮 RAG 命中构建同类题卡片（去重、排除当前题、最多 {@link #MAX_QUESTION_CARDS} 条）。
     * RAG 不可用（ES 未部署 / 无命中）时降级为按标签从 MySQL 选题，保证功能可用。
     * 卡片数据由后端组装成 JSON 下发，前端只按 QuestionCard 类型渲染，禁止解析文本。
     */
    private List<Map<String, Object>> buildQuestionCards(List<com.leisure.mianshiya.agent.rag.RagHit> hits,
                                                        Long currentQuestionId) {
        List<Map<String, Object>> cards = new ArrayList<>();
        if (hits != null && !hits.isEmpty()) {
            Set<Long> seen = new LinkedHashSet<>();
            for (com.leisure.mianshiya.agent.rag.RagHit hit : hits) {
                Long questionId = hit.getQuestionId();
                if (questionId == null || hit.isCurrentQuestion() || questionId.equals(currentQuestionId)) {
                    continue;
                }
                if (!seen.add(questionId)) {
                    continue;
                }
                Question question = questionService.getQuestionWithCache(questionId);
                if (question == null) {
                    continue;
                }
                cards.add(toQuestionCard(question));
                if (cards.size() >= MAX_QUESTION_CARDS) {
                    break;
                }
            }
        }
        if (cards.isEmpty() && currentQuestionId != null) {
            cards = recommendByTags(currentQuestionId);
        }
        return cards;
    }

    /** 按当前题目标签从题库兜底推荐同类题 */
    private List<Map<String, Object>> recommendByTags(Long currentQuestionId) {
        Question current = questionService.getQuestionWithCache(currentQuestionId);
        if (current == null) {
            return Collections.emptyList();
        }
        List<String> tags = parseTags(current.getTags());
        if (tags.isEmpty()) {
            return Collections.emptyList();
        }
        com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Question> wrapper =
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<>();
        wrapper.eq("isDelete", 0)
                .ne("id", currentQuestionId)
                .and(w -> {
                    for (int i = 0; i < tags.size(); i++) {
                        String like = "\"" + tags.get(i) + "\"";
                        if (i == 0) {
                            w.like("tags", like);
                        } else {
                            w.or().like("tags", like);
                        }
                    }
                })
                .orderByDesc("priority")
                .last("limit " + MAX_QUESTION_CARDS);
        List<Question> questions = questionService.list(wrapper);
        List<Map<String, Object>> cards = new ArrayList<>();
        for (Question question : questions) {
            cards.add(toQuestionCard(question));
        }
        return cards;
    }

    private static Map<String, Object> toQuestionCard(Question question) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("id", question.getId());
        card.put("title", question.getTitle());
        card.put("tags", parseTags(question.getTags()));
        card.put("summary", summarize(question.getContent()));
        card.put("url", "/question/" + question.getId());
        List<Map<String, Object>> actions = new ArrayList<>();
        actions.add(cardAction("view_bank", "查看题目"));
        actions.add(cardAction("add_bank", "加入题库"));
        actions.add(cardAction("solve", "去解答"));
        card.put("actions", actions);
        return card;
    }

    private static Map<String, Object> cardAction(String type, String label) {
        Map<String, Object> action = new LinkedHashMap<>();
        action.put("type", type);
        action.put("label", label);
        return action;
    }

    /** 标签以 JSON 数组字符串存储，如 ["Java","并发"] */
    private static List<String> parseTags(String tags) {
        if (StringUtils.isBlank(tags)) {
            return Collections.emptyList();
        }
        try {
            return JSON.parseArray(tags, String.class);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /** 摘要：去掉 Markdown 符号并压平空白，截断到 120 字 */
    private static String summarize(String content) {
        if (StringUtils.isBlank(content)) {
            return "";
        }
        String text = content.replaceAll("[#>*`_\\-]", "").replaceAll("\\s+", " ").trim();
        return text.length() > 120 ? text.substring(0, 120) + "…" : text;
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

package com.leisure.mianshiya.agent;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leisure.mianshiya.ai.AiProvider;
import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatOptions;
import com.leisure.mianshiya.ai.ChatRole;
import com.leisure.mianshiya.ai.ToolCall;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Agent 执行引擎（ReAct 循环）。
 * <p>
 * 一轮用户消息的处理流程：
 * <ol>
 *   <li>把用户消息追加进会话</li>
 *   <li>循环：组装上下文（系统提示 + 历史）→ 调 {@link AiProvider#chat}（带工具声明）</li>
 *   <li>模型返回工具调用 → Harness 执行工具 → 把结果作为 tool 消息回灌 → 回到第 2 步</li>
 *   <li>模型返回纯文本（无工具调用）→ 作为最终答复，流式推给前端，结束本轮</li>
 * </ol>
 * 终止条件：模型给最终答复 / 达到步数上限 / 执行异常。任何情况下会话都会被 save，状态会落定。
 * <p>
 * 设计原则：Harness 不感知具体 provider、不感知具体工具实现，全靠接口编排——
 * 换模型、加工具、换存储都不动这里。
 */
@Slf4j
@Service
public class AgentLoop {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 单轮用户消息内最多执行多少步（一次模型调用算一步）。防模型死循环调工具烧钱。
     */
    private static final int DEFAULT_MAX_STEPS = 6;

    private final AiProvider aiProvider;
    private final ToolRegistry toolRegistry;
    private final AgentSessionStore sessionStore;
    private final AgentPromptFactory promptFactory;

    /** 停止信号；单测直接 new AgentLoop 时为 null，不参与判定 */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AgentStopService stopService;

    /** Agent 运行参数；单测为 null 时用类内默认值 */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.leisure.mianshiya.ai.AiProperties aiProperties;

    /** 长会话压缩；单测可不装配 */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ContextSummarizer contextSummarizer;

    /** 答案 5 维质量评分器；单测可不装配（AiProperties 开关关时跳过） */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.leisure.mianshiya.ai.QualityScorer qualityScorer;

    public AgentLoop(AiProvider aiProvider, ToolRegistry toolRegistry, AgentSessionStore sessionStore) {
        this(aiProvider, toolRegistry, sessionStore, new AgentPromptFactory());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AgentLoop(AiProvider aiProvider, ToolRegistry toolRegistry, AgentSessionStore sessionStore,
                     AgentPromptFactory promptFactory) {
        this.aiProvider = aiProvider;
        this.toolRegistry = toolRegistry;
        this.sessionStore = sessionStore;
        this.promptFactory = promptFactory;
    }

    public AiReply run(AgentSession session, String userMessage, AgentEventListener listener) {
        return run(session, ChatMessage.builder().role(ChatRole.USER).content(userMessage).build(),
                listener, DEFAULT_MAX_STEPS);
    }

    public AiReply run(AgentSession session, String userMessage, AgentEventListener listener, int maxSteps) {
        return run(session, ChatMessage.builder().role(ChatRole.USER).content(userMessage).build(),
                listener, maxSteps);
    }

    /**
     * 带完整用户消息（可含 clientMsgId）的执行入口：先落库用户消息，再跑 ReAct 循环。
     */
    public AiReply run(AgentSession session, ChatMessage userMessage, AgentEventListener listener) {
        return run(session, userMessage, listener, resolveMaxSteps());
    }

    public AiReply run(AgentSession session, ChatMessage userMessage, AgentEventListener listener, int maxSteps) {
        if (userMessage.getStatus() == null) {
            userMessage.setStatus("DONE");
        }
        session.addMessage(userMessage);
        sessionStore.saveMessage(session.getId(), userMessage);
        // 首条消息顺便生成会话标题，历史页才有可读的名字
        if (StrUtil.isBlank(session.getTitle())) {
            String raw = userMessage.getContent() == null ? ""
                    : userMessage.getContent().replaceAll("\\s+", " ").trim();
            if (StrUtil.isNotBlank(raw)) {
                session.setTitle(raw.length() > 24 ? raw.substring(0, 24) + "…" : raw);
            }
        }
        session.setState(AgentSessionState.RUNNING);
        try {
            for (int step = 1; step <= maxSteps; step++) {
                if (stopService != null && stopService.isStopped(session.getId())) {
                    return finishByCancel(session, listener);
                }
                session.setStepCount(step);
                List<ChatMessage> context = buildContext(session);
                long t0 = System.currentTimeMillis();
                AiReply reply = aiProvider.chatStream(context, toolRegistry.listToolDefs(session.getType()),
                        ChatOptions.builder().build(), listener::onAnswerDelta);
                long costMs = System.currentTimeMillis() - t0;
                session.addTokens(reply.getInputTokens(), reply.getOutputTokens());

                List<ToolCall> calls = reply.getToolCalls();
                if (calls == null || calls.isEmpty()) {
                    // 模型给出最终答复 → 结束本轮
                    return finishWithAnswer(session, reply, costMs, listener);
                }
                // 模型请求工具调用 → 执行并把 observation 喂回去，继续循环
                requestAndRunTools(session, reply, calls, costMs, listener);
            }
            return finishByStepLimit(session, maxSteps, listener);
        } catch (Exception e) {
            return finishByException(session, e, listener);
        } finally {
            sessionStore.save(session);
        }
    }

    private AiReply finishWithAnswer(AgentSession session, AiReply reply, long costMs,
                                     AgentEventListener listener) {
        // 出口守卫：落库、步骤、流式都用守卫后的内容，系统提示哨兵串不外泄
        reply.setContent(PromptFence.guardOutput(reply.getContent()));
        // 5 维质量评分：开关 + 打分器装配 + 非空内容，三个条件都满足才打
        try {
            if (aiProperties != null && aiProperties.getAgent().isQualityScoreEnabled()
                    && qualityScorer != null && StrUtil.isNotBlank(reply.getContent())) {
                String userQuery = extractLastUserQuery(session);
                reply.setQualityScore(qualityScorer.score(userQuery, reply.getContent()));
            }
        } catch (Exception e) {
            // 打分失败绝对不能阻断回答：catch 后 qualityScore 保持 null，主流程继续
            log.warn("质量评分失败，跳过打分：{}", e.getMessage());
        }
        session.addMessage(ChatMessage.builder()
                .role(ChatRole.ASSISTANT)
                .content(reply.getContent())
                .tokens(reply.getOutputTokens())
                .build());
        listener.onStep(step(session, AgentStepKind.MODEL, null, reply.getContent(), costMs));
        session.setState(AgentSessionState.WAITING_USER);
        listener.onDone(reply);
        return reply;
    }

    private void requestAndRunTools(AgentSession session, AiReply reply, List<ToolCall> calls,
                                    long costMs, AgentEventListener listener) {
        listener.onStep(step(session, AgentStepKind.MODEL, null, "模型请求调用 " + calls.size() + " 个工具", costMs));
        // 先把「带 tool_calls 的 assistant 消息」记入历史，否则模型下一轮看不到自己请求过什么
        session.addMessage(ChatMessage.builder()
                .role(ChatRole.ASSISTANT)
                .content(reply.getContent())
                .toolCalls(calls)
                .build());
        for (ToolCall call : calls) {
            listener.onStep(step(session, AgentStepKind.TOOL_CALL, call.getName(), call.getArguments(), 0L));
            ToolResult result = executeTool(session, call);
            listener.onStep(step(session, AgentStepKind.TOOL_RESULT, call.getName(),
                    result.isSuccess() ? result.getOutput() : result.getError(), 0L));
            session.addMessage(ChatMessage.builder()
                    .role(ChatRole.TOOL)
                    .toolCallId(call.getId())
                    .name(call.getName())
                    .content(result.isSuccess() ? result.getOutput() : "ERROR: " + result.getError())
                    .build());
        }
    }

    private AgentStep step(AgentSession session, AgentStepKind kind, String toolName, String content, long costMs) {
        return AgentStep.builder()
                .seq(session.nextStepSeq())
                .kind(kind)
                .toolName(toolName)
                .content(content)
                .costMs(costMs)
                .build();
    }

    private AiReply finishByCancel(AgentSession session, AgentEventListener listener) {
        String msg = "已停止生成";
        log.info("会话 {} 收到停止信号，提前结束本轮", session.getId());
        session.addMessage(ChatMessage.builder().role(ChatRole.ASSISTANT).content(msg).build());
        session.setState(AgentSessionState.WAITING_USER);
        AiReply reply = new AiReply(msg, 0, 0);
        listener.onDone(reply);
        return reply;
    }

    private AiReply finishByStepLimit(AgentSession session, int maxSteps, AgentEventListener listener) {
        String msg = "达到最大工具调用步数 " + maxSteps + "，本轮强制结束";
        log.warn("会话 {} 达到步数上限 {} 步", session.getId(), maxSteps);
        session.addMessage(ChatMessage.builder().role(ChatRole.ASSISTANT).content(msg).build());
        listener.onError(msg);
        session.setState(AgentSessionState.WAITING_USER);
        AiReply reply = new AiReply(msg, 0, 0);
        listener.onDone(reply);
        return reply;
    }

    private AiReply finishByException(AgentSession session, Exception e, AgentEventListener listener) {
        session.setState(AgentSessionState.FAILED);
        log.error("会话 {} 执行失败", session.getId(), e);
        String msg = "执行失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        session.setLastError(msg);
        listener.onError(msg);
        AiReply reply = new AiReply("", 0, 0);
        listener.onDone(reply);
        // 对外抛出，让上层（controller / 测试）能感知失败；状态已落定、会话已保存
        throw new RuntimeException("agent loop failed: " + msg, e);
    }

    /**
     * 组装模型上下文：系统提示（人设 + 安全规则 + 本轮预检索片段）在前，随后是会话历史快照。
     * <p>
     * 不可信数据在这里统一围栏（{@link PromptFence}）：预检索片段在 System 位、工具返回在 Tool 位，
     * 都是「数据混进指令通道」的典型位置。围栏只在装配层做，不改动落库的原始消息。
     * 上下文裁剪（滑窗 / 摘要）见 ContextGuard，先裁剪再围栏，避免截断把闭合标签切掉。
     */
    private List<ChatMessage> buildContext(AgentSession session) {
        StringBuilder system = new StringBuilder(promptFactory.build(session));
        system.append("\n\n").append(PromptFence.RULES);
        // 确定性预检索片段并入系统提示：System 提示位置固定，不会被历史滑窗裁掉
        String fencedRag = PromptFence.wrap("题库检索片段", session.getTurnRagContext());
        if (StrUtil.isNotBlank(fencedRag)) {
            system.append("\n\n").append(fencedRag);
        }
        // 长会话压缩：先决定哪些历史进上下文（可能触发摘要生成），摘要本身固定放 System 位
        List<ChatMessage> history = session.snapshotMessages();
        if (contextSummarizer != null) {
            history = contextSummarizer.recentMessages(session);
        }
        String fencedSummary = PromptFence.wrap("早期对话摘要", session.getHistorySummary());
        if (StrUtil.isNotBlank(fencedSummary)) {
            system.append("\n\n【早期对话摘要】以下是对更早对话的压缩摘要，用于延续上下文：\n").append(fencedSummary);
        }
        List<ChatMessage> context = new ArrayList<>();
        context.add(ChatMessage.builder()
                .role(ChatRole.SYSTEM)
                .content(system.toString())
                .build());
        context.addAll(history);
        int maxTokens = aiProperties == null ? 6000 : aiProperties.getAgent().getMaxContextTokens();
        int maxTurns = aiProperties == null ? 6 : aiProperties.getAgent().getMaxHistoryTurns();
        List<ChatMessage> trimmed = ContextGuard.trim(context, maxTokens, maxTurns);
        List<ChatMessage> fenced = new ArrayList<>(trimmed.size());
        for (ChatMessage message : trimmed) {
            fenced.add(message.getRole() == ChatRole.TOOL ? fenceToolMessage(message) : message);
        }
        return fenced;
    }

    private ChatMessage fenceToolMessage(ChatMessage message) {
        return ChatMessage.builder()
                .role(ChatRole.TOOL)
                .toolCallId(message.getToolCallId())
                .name(message.getName())
                .content(PromptFence.wrap("工具返回", message.getContent()))
                .build();
    }

    private int resolveMaxSteps() {
        return aiProperties == null ? DEFAULT_MAX_STEPS : aiProperties.getAgent().getMaxSteps();
    }

    private ToolResult executeTool(AgentSession session, ToolCall call) {
        Tool tool = toolRegistry.get(call.getName());
        if (tool == null) {
            return ToolResult.fail("未知工具：" + call.getName());
        }
        Map<String, Object> args = parseArgs(call.getArguments());
        try {
            return tool.execute(new ToolContext(session.getId(), session.getUserId(), call.getArguments(), args,
                    session));
        } catch (Exception e) {
            log.warn("工具 {} 执行异常", call.getName(), e);
            return ToolResult.fail("工具执行异常：" + e.getMessage());
        }
    }

    /** 取会话里最后一条 user 消息（用户原始 query，用于质量评分的 relevance 维度） */
    private String extractLastUserQuery(AgentSession session) {
        List<ChatMessage> messages = session.snapshotMessages();
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage m = messages.get(i);
            if (m.getRole() == ChatRole.USER) {
                return m.getContent();
            }
        }
        return null;
    }

    private Map<String, Object> parseArgs(String arguments) {
        if (StrUtil.isBlank(arguments)) {
            return Collections.emptyMap();
        }
        try {
            return MAPPER.readValue(arguments, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            // 模型生成的参数不是合法 JSON：给空 map，让工具自己判必填项，循环不中断
            return Collections.emptyMap();
        }
    }
}

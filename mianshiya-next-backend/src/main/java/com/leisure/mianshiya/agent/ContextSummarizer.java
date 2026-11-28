package com.leisure.mianshiya.agent;

import cn.hutool.core.util.StrUtil;
import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.ai.AiPrompt;
import com.leisure.mianshiya.ai.AiProvider;
import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatRole;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 长会话压缩：未被摘要覆盖的用户轮数超过阈值时，把「滑窗之外」的历史压成一段摘要。
 * <p>
 * 设计要点：
 * <ul>
 *   <li><b>摘要固定放 System 位</b>（AgentLoop 装配），不会被 {@link ContextGuard} 的滑窗裁掉；
 *       被摘要覆盖的消息 messages[0, summaryUpTo) 不再送入模型，不重复花 token。</li>
 *   <li><b>增量合并</b>：再次触发时把「旧摘要 + 新增对话」一起交给模型产出合并摘要，摘要体积有上限
 *       （summaryMaxChars），不随会话无限增长。</li>
 *   <li><b>切点对齐到用户轮</b>：不会把 assistant 的 tool_call 与 tool 结果切成两半。</li>
 *   <li><b>失败退回纯滑窗</b>：摘要调用异常只打 WARN，上下文退化为原有行为，不阻断对话。</li>
 *   <li>摘要由模型生成、内容源自用户发言，进 System 位时经 {@link PromptFence#wrap} 围栏。</li>
 * </ul>
 * 摘要落库在 loop 结束时的 session save（ai_session.historySummary）；中途崩溃最多重算一次，无副作用。
 */
@Slf4j
@Component
public class ContextSummarizer {

    private static final int DEFAULT_AFTER_TURNS = 12;

    private static final int DEFAULT_KEEP_TURNS = 6;

    private static final int DEFAULT_MAX_CHARS = 600;

    /**
     * 每条消息送摘要时的截断长度
     */
    private static final int TRANSCRIPT_MSG_LIMIT = 400;

    private final AiProvider aiProvider;

    private final AiProperties aiProperties;

    @Autowired
    public ContextSummarizer(AiProvider aiProvider, @Autowired(required = false) AiProperties aiProperties) {
        this.aiProvider = aiProvider;
        this.aiProperties = aiProperties;
    }

    /**
     * 返回应进入上下文的近期消息；超过阈值时先更新 session 上的摘要（historySummary / summaryUpTo）。
     */
    public List<ChatMessage> recentMessages(AgentSession session) {
        List<ChatMessage> all = session.snapshotMessages();
        int upTo = Math.min(session.getSummaryUpTo(), all.size());
        List<ChatMessage> recent = new ArrayList<>(all.subList(upTo, all.size()));
        int afterTurns = afterTurns();
        if (afterTurns <= 0) {
            return recent;
        }
        int keepMessages = keepTurns() * 2;
        if (countUser(recent) <= afterTurns || recent.size() <= keepMessages) {
            return recent;
        }
        int cut = alignToUserStart(recent, recent.size() - keepMessages);
        if (cut <= 0) {
            return recent;
        }
        List<ChatMessage> toSummarize = recent.subList(0, cut);
        try {
            AiReply reply = aiProvider.complete(new AiPrompt(summarySystem(), summaryUser(session.getHistorySummary(), toSummarize)));
            String merged = StrUtil.maxLength(StrUtil.trimToEmpty(reply.getContent()), maxChars());
            if (StrUtil.isBlank(merged)) {
                return recent;
            }
            session.setHistorySummary(merged);
            session.setSummaryUpTo(upTo + cut);
            session.addTokens(reply.getInputTokens(), reply.getOutputTokens());
            log.info("会话 {} 长会话压缩：摘要覆盖 {} 条历史，摘要 {} 字，本次摘要消耗 {} tokens",
                    session.getId(), cut, merged.length(), reply.getInputTokens() + reply.getOutputTokens());
            return new ArrayList<>(recent.subList(cut, recent.size()));
        } catch (Exception e) {
            log.warn("会话 {} 长会话压缩失败，退回纯滑窗：{}", session.getId(), e.getMessage());
            return recent;
        }
    }

    /**
     * 切点向前对齐到下一条 USER 消息（保持 tool_call / tool 结果成对）；找不到返回 0 表示不压缩
     */
    static int alignToUserStart(List<ChatMessage> messages, int cut) {
        for (int i = Math.max(cut, 0); i < messages.size(); i++) {
            if (messages.get(i).getRole() == ChatRole.USER) {
                return i;
            }
        }
        return 0;
    }

    static int countUser(List<ChatMessage> messages) {
        int n = 0;
        for (ChatMessage m : messages) {
            if (m.getRole() == ChatRole.USER) {
                n++;
            }
        }
        return n;
    }

    private String summarySystem() {
        return "你是对话记录压缩助手。把「用户与 AI 解题助手」的对话压缩成要点摘要，必须保留："
                + "用户的目标与背景、已经解决的问题及结论、尚未解决的问题、用户的偏好或明确要求记住的信息。"
                + "只输出摘要正文（不要标题、不要解释），不超过 " + maxChars() + " 字。";
    }

    private String summaryUser(String oldSummary, List<ChatMessage> messages) {
        StringBuilder sb = new StringBuilder();
        if (StrUtil.isNotBlank(oldSummary)) {
            sb.append("已有摘要：\n").append(oldSummary).append("\n\n");
        }
        sb.append("新增对话：\n");
        for (ChatMessage m : messages) {
            if (m.getRole() != ChatRole.USER && m.getRole() != ChatRole.ASSISTANT) {
                continue;
            }
            if (StrUtil.isBlank(m.getContent())) {
                continue;
            }
            sb.append(m.getRole() == ChatRole.USER ? "用户：" : "助手：")
                    .append(StrUtil.maxLength(m.getContent().trim(), TRANSCRIPT_MSG_LIMIT)).append('\n');
        }
        sb.append("\n请输出合并后的摘要");
        return sb.toString();
    }

    private int afterTurns() {
        return aiProperties == null ? DEFAULT_AFTER_TURNS : aiProperties.getAgent().getSummarizeAfterTurns();
    }

    private int keepTurns() {
        return aiProperties == null ? DEFAULT_KEEP_TURNS : aiProperties.getAgent().getSummaryKeepTurns();
    }

    private int maxChars() {
        return aiProperties == null ? DEFAULT_MAX_CHARS : aiProperties.getAgent().getSummaryMaxChars();
    }
}

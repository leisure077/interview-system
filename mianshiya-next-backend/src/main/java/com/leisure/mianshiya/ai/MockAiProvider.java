package com.leisure.mianshiya.ai;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * 本地 mock provider：不调用任何外部服务，按提示词生成一段稳定的占位讲解。
 * <p>
 * 它存在是为了让链路其余部分（缓存 key、单飞回源、落库、token 记账、限流降级）
 * 能在零成本、不持有任何 API Key 的情况下先跑通并拿到数据。
 * 正文刻意写明自己是占位内容，避免被误当成模型质量。
 * <p>
 * token 数在这里是按字符估算的（中文约 2 字符一个 token）；换成真实 provider 后
 * 应当改用接口返回的 usage 字段，估算值不能当账单依据。
 * <p>
 * {@link #chat} 模拟一个确定性的工具调用循环：用户发言 → 请求调用 echo 工具 →
 * 拿到工具返回 → 给出最终答复。这样 Harness 的 ReAct 循环在零成本下就能端到端跑通，
 * 前端的「工具调用中」可视化也有数据可看。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockAiProvider implements AiProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 模拟模型出字的间隔，只影响首屏观感和流式测试，不影响结果内容
     */
    private static final long CHUNK_DELAY_MILLIS = 40L;

    @Override
    public String providerName() {
        return "mock";
    }

    @Override
    public String modelCode() {
        return "local-template";
    }

    @Override
    public AiReply complete(AiPrompt prompt) {
        String subject = extractSubject(prompt.getUser());
        String content = buildContent(subject);
        int inputTokens = estimateTokens(prompt.getSystem()) + estimateTokens(prompt.getUser());
        int outputTokens = estimateTokens(content);
        log.info("mock provider 生成讲解：subject={}, 估算 token 输入 {} 输出 {}", subject, inputTokens, outputTokens);
        return new AiReply(content, inputTokens, outputTokens);
    }

    @Override
    public AiReply chat(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions options) {
        ChatMessage last = messages.get(messages.size() - 1);
        boolean hasRetrieve = tools != null && tools.stream().anyMatch(t -> "retrieve_knowledge".equals(t.getName()));
        // 0) 有 RAG 工具时优先走检索：用户发言 → 检索 → 基于检索结果给结构化陪练答复
        if (hasRetrieve) {
            ChatMessage lastTool = lastToolMessage(messages);
            if (lastTool != null && "retrieve_knowledge".equals(lastTool.getName())) {
                return finalizeWithKnowledge(lastTool.getContent());
            }
            if (last.getRole() == ChatRole.USER) {
                String userText = lastUserContent(messages);
                String args = toQueryArgs(userText);
                ToolCall tc = new ToolCall("call_mock_" + System.nanoTime(), "retrieve_knowledge", args);
                log.info("mock provider 模拟请求工具调用：retrieve_knowledge args={}", args);
                sleepQuietly(CHUNK_DELAY_MILLIS);
                return new AiReply("", estimateTokens(userText) * 2, 0, Collections.singletonList(tc));
            }
        }
        // 1) 上一轮是工具返回 → 给出最终答复（结束循环）
        if (last.getRole() == ChatRole.TOOL) {
            String content = "已调用工具 `" + last.getName() + "`，返回："
                    + StrUtil.nullToEmpty(last.getContent()) + "。（mock 最终答复，未接真实模型）";
            sleepQuietly(CHUNK_DELAY_MILLIS);
            return new AiReply(content, estimateTokens(content) * 2, estimateTokens(content), null);
        }
        // 2) 声明了 echo 工具 → 请求调用它，把用户最后一条原文传进去
        boolean hasEcho = tools != null && tools.stream().anyMatch(t -> "echo".equals(t.getName()));
        if (hasEcho) {
            String userText = lastUserContent(messages);
            String args = toJsonArgs(userText);
            ToolCall tc = new ToolCall("call_mock_" + System.nanoTime(), "echo", args);
            log.info("mock provider 模拟请求工具调用：echo args={}", args);
            sleepQuietly(CHUNK_DELAY_MILLIS);
            return new AiReply("", estimateTokens(userText) * 2, 0, Collections.singletonList(tc));
        }
        // 3) 没有工具可用 → 退化成普通单轮答复
        String userText = lastUserContent(messages);
        return complete(new AiPrompt("", userText));
    }

    private ChatMessage lastToolMessage(List<ChatMessage> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i).getRole() == ChatRole.TOOL) {
                return messages.get(i);
            }
        }
        return null;
    }

    /**
     * 有检索结果时的结构化陪练答复：结论 / 引导 / 下一步，并标注引用来源（mock 占位）
     */
    private AiReply finalizeWithKnowledge(String observation) {
        String excerpt = StrUtil.maxLength(StrUtil.nullToEmpty(observation), 300);
        String content = String.join("\n",
                "## 一句话结论",
                "（本地 mock 生成的占位内容，未接真实模型）先用检索到的知识定位思路，再自己动手推导。",
                "",
                "## 引导与要点",
                "- 参考片段：" + excerpt.replace("\n", " "),
                "- 先复述题目要解决的问题，再列出已知条件与约束",
                "- 把问题拆成 2~3 个可验证的小步骤，每步想清楚输入与输出",
                "",
                "## 下一步提示",
                "- 说说你打算从哪一步开始？卡住的地方具体在哪？");
        sleepQuietly(CHUNK_DELAY_MILLIS);
        return new AiReply(content, estimateTokens(observation) + 50, estimateTokens(content), null);
    }

    private String lastUserContent(List<ChatMessage> messages) {
        return messages.stream()
                .filter(m -> m.getRole() == ChatRole.USER)
                .map(ChatMessage::getContent)
                .filter(s -> s != null && !s.isEmpty())
                .reduce((first, second) -> second)
                .orElse("");
    }

    private String toJsonArgs(String text) {
        try {
            return MAPPER.writeValueAsString(Collections.singletonMap("text", text));
        } catch (Exception e) {
            return "{\"text\":\"\"}";
        }
    }

    /**
     * retrieve_knowledge 的参数名是 query，不是 text；mock 也必须遵守工具 schema，
     * 否则零成本链路会稳定地拿到「query 不能为空」，把工具调用误判成可用。
     */
    private String toQueryArgs(String text) {
        try {
            String query = StrUtil.maxLength(StrUtil.nullToEmpty(text), 200);
            return MAPPER.writeValueAsString(Collections.singletonMap("query", query));
        } catch (Exception e) {
            return "{\"query\":\"\"}";
        }
    }

    /**
     * 刻意在块与块之间等一会儿：真实模型的增量是「一秒来一截」，本地一次给完的话，
     * SSE、前端渲染、超时与中断这些只有在时间差里才会暴露的问题就全都测不到。
     */
    @Override
    public AiReply stream(AiPrompt prompt, Consumer<String> onChunk) {
        AiReply reply = complete(prompt);
        for (String chunk : AiStreamChunker.split(reply.getContent())) {
            onChunk.accept(chunk);
            sleepQuietly(CHUNK_DELAY_MILLIS);
        }
        return reply;
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 只取提示词里的题目行做标题，正文其余部分与输入无关，保证同一题目多次生成结果一致
     */
    private String extractSubject(String userPrompt) {
        if (StrUtil.isBlank(userPrompt)) {
            return "未知题目";
        }
        String firstLine = userPrompt.split("\n", 2)[0];
        return StrUtil.maxLength(StrUtil.removePrefix(firstLine.trim(), "题目："), 40);
    }

    private String buildContent(String subject) {
        return String.join("\n",
                "## 一句话结论",
                "（本地 mock 生成的占位讲解，用于验证链路，不代表模型输出质量）题目：" + subject,
                "",
                "## 要点",
                "- 本段内容由模板生成，没有调用任何模型服务",
                "- 同一题目的提示词不变时，生成结果逐字一致，便于回归对比",
                "- 换成真实 provider 后，这段会被模型输出替换，缓存 key 与落库结构不变",
                "",
                "## 面试追问方向",
                "- 结合题面自己展开：模板无法给出真实讲解");
    }

    private int estimateTokens(String text) {
        return StrUtil.isBlank(text) ? 0 : Math.max(1, text.length() / 2);
    }
}

package com.leisure.mianshiya.ai;

import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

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
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockAiProvider implements AiProvider {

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

package com.leisure.mianshiya.ai;

import java.util.List;
import java.util.function.Consumer;

/**
 * 生成讲解的模型层出口。
 * <p>
 * 业务侧只认这个接口，不认具体厂商：换模型、换供应商、把 key 从环境变量注入，
 * 都只影响实现类和一段配置，不动缓存 key、落库结构和接口契约。
 */
public interface AiProvider {

    /**
     * provider 名称，落库用于区分这条结果是谁生成的
     */
    String providerName();

    /**
     * 模型编码，落库用于追溯是哪版模型生成的
     */
    String modelCode();

    /**
     * 同步生成整段讲解（单轮，无工具）
     */
    AiReply complete(AiPrompt prompt);

    /**
     * 多轮对话，可携带工具声明。
     * <p>
     * 默认实现退化成「取最后一条 user 消息走 {@link #complete}」，不支持多轮 / 工具的 provider
     * 可以不覆写；支持的 provider（mock / gemini / …）覆写此方法，解析返回里的 tool_calls。
     *
     * @param messages 完整上下文（含 system / 历史 / 工具返回）
     * @param tools    本轮可用工具声明，为空表示不允许调工具
     * @param options  可选参数（maxTokens / temperature 等），可为 null
     * @return 模型返回；{@link AiReply#getToolCalls()} 非空时 Harness 会执行工具并把结果喂回来
     */
    default AiReply chat(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions options) {
        String system = messages.stream()
                .filter(m -> m.getRole() == ChatRole.SYSTEM)
                .map(ChatMessage::getContent)
                .filter(s -> s != null && !s.isEmpty())
                .reduce((a, b) -> a + "\n" + b)
                .orElse("");
        String user = messages.stream()
                .filter(m -> m.getRole() == ChatRole.USER)
                .map(ChatMessage::getContent)
                .filter(s -> s != null && !s.isEmpty())
                .reduce((first, second) -> second)
                .orElse("");
        return complete(new AiPrompt(system, user));
    }

    /**
     * 多轮流式对话：模型边说边把增量交给 onChunk，返回聚合后的完整结果。
     * <p>
     * 真流式的 provider（OpenAI 兼容端点）覆写此方法并在请求体里带 {@code stream=true}；
     * 不支持的 provider 继承默认实现，退化成整段取回后本地切块，上层无感知。
     *
     * @param messages 完整上下文（含 system / 历史 / 工具返回）
     * @param tools    本轮可用工具声明，为空表示不允许调工具
     * @param options  可选参数（maxTokens / temperature 等），可为 null
     * @param onChunk  每收到一个正文增量就回调一次，用于 SSE 推给前端
     * @return 模型返回；toolCalls 非空时 Harness 会执行工具并把结果喂回来
     */
    default AiReply chatStream(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions options,
                               Consumer<String> onChunk) {
        AiReply reply = chat(messages, tools, options);
        AiStreamChunker.forEach(reply.getContent(), onChunk);
        return reply;
    }

    /**
     * 边生成边把增量吐给 onChunk，返回聚合后的完整结果（要落库、要记账）。
     * <p>
     * 不支持流式的实现直接继承默认方法即可：退化成整段一次给出，上层不用改。
     */
    default AiReply stream(AiPrompt prompt, Consumer<String> onChunk) {
        AiReply reply = complete(prompt);
        AiStreamChunker.forEach(reply.getContent(), onChunk);
        return reply;
    }
}

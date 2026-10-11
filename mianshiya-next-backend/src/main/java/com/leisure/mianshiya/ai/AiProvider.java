package com.leisure.mianshiya.ai;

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
     * 同步生成整段讲解
     */
    AiReply complete(AiPrompt prompt);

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

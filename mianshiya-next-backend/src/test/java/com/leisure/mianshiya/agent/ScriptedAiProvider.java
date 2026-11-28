package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.AiPrompt;
import com.leisure.mianshiya.ai.AiProvider;
import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ChatOptions;
import com.leisure.mianshiya.ai.ChatRole;
import com.leisure.mianshiya.ai.ToolDef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

/**
 * 测试用 provider：按脚本顺序返回 AiReply，记录每次收到的上下文，供断言循环行为。
 */
class ScriptedAiProvider implements AiProvider {

    private final Queue<AiReply> replies = new LinkedList<>();
    private final List<List<ChatMessage>> seenContexts = new ArrayList<>();

    void addReply(AiReply reply) {
        replies.add(reply);
    }

    int callCount() {
        return seenContexts.size();
    }

    List<ChatMessage> lastContext() {
        return seenContexts.get(seenContexts.size() - 1);
    }

    /** 每次模型调用收到的上下文（按调用顺序），供断言多步场景 */
    List<List<ChatMessage>> seenContexts() {
        return seenContexts;
    }

    @Override
    public String providerName() {
        return "scripted";
    }

    @Override
    public String modelCode() {
        return "scripted";
    }

    @Override
    public AiReply complete(AiPrompt prompt) {
        return chat(Collections.singletonList(ChatMessage.builder()
                .role(ChatRole.USER).content(prompt.getUser()).build()),
                Collections.emptyList(), null);
    }

    @Override
    public AiReply chat(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions options) {
        seenContexts.add(new ArrayList<>(messages));
        AiReply reply = replies.poll();
        return reply != null ? reply : new AiReply("（脚本已耗尽）", 0, 0);
    }
}

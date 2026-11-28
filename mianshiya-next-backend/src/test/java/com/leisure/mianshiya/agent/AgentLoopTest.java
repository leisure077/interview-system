package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.AiProvider;
import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.ai.MockAiProvider;
import com.leisure.mianshiya.ai.ToolCall;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AgentLoop 的循环行为测试。纯单元测试，不起 Spring 上下文、不连中间件：
 * 直接拼装 provider / 工具 / store，断言 ReAct 循环的终止、回灌、熔断、异常兜底。
 */
class AgentLoopTest {

    private static final String ECHO_ARGS = "{\"text\":\"hi\"}";

    private CollectingListener runWith(ScriptedAiProvider provider, String userMessage, int maxSteps) {
        return runWith(provider, userMessage, maxSteps, new EchoTool());
    }

    private CollectingListener runWith(ScriptedAiProvider provider, String userMessage, int maxSteps,
                                       Tool... tools) {
        InMemoryAgentSessionStore store = new InMemoryAgentSessionStore();
        ToolRegistry registry = new ToolRegistry(Arrays.asList(tools));
        AgentLoop loop = new AgentLoop(provider, registry, store);
        AgentSession session = store.create(1L, AgentSessionType.CHAT, "测试会话");
        CollectingListener listener = new CollectingListener();
        if (maxSteps <= 0) {
            loop.run(session, userMessage, listener);
        } else {
            loop.run(session, userMessage, listener, maxSteps);
        }
        return listener;
    }

    @Test
    void normalLoopShouldCallToolOnceThenFinalize() {
        ScriptedAiProvider provider = new ScriptedAiProvider();
        provider.addReply(new AiReply("", 3, 0,
                Collections.singletonList(new ToolCall("c1", "echo", ECHO_ARGS))));
        provider.addReply(new AiReply("最终答复", 3, 2, null));

        CollectingListener listener = runWith(provider, "你好", 0);

        assertEquals(2, provider.callCount(), "工具调用后应再调一次模型拿最终答复");
        assertEquals("最终答复", listener.done.getContent());
        // 步骤流：模型(请求工具) → 工具调用 → 工具返回 → 模型(最终答复)
        assertEquals(AgentStepKind.TOOL_CALL,
                listener.steps.stream().filter(s -> s.getKind() == AgentStepKind.TOOL_CALL)
                        .findFirst().orElseThrow().getKind());
        assertTrue(listener.joinedDeltas().contains("最终答复"), "最终答复应按流式增量推完");
    }

    @Test
    void toolObservationShouldBeFedBackToNextModelCall() {
        ScriptedAiProvider provider = new ScriptedAiProvider();
        provider.addReply(new AiReply("", 3, 0,
                Collections.singletonList(new ToolCall("c1", "echo", ECHO_ARGS))));
        provider.addReply(new AiReply("ok", 3, 2, null));

        runWith(provider, "你好", 0);

        List<com.leisure.mianshiya.ai.ChatMessage> secondCallContext = provider.lastContext();
        // 第二次模型调用的上下文里必须带上工具返回，且 toolCallId 关联回 c1
        // （装配层会用 PromptFence 把工具返回围栏化，所以这里是包含断言而非全等）
        boolean hasToolObservation = secondCallContext.stream()
                .anyMatch(m -> m.getRole() == com.leisure.mianshiya.ai.ChatRole.TOOL
                        && "c1".equals(m.getToolCallId())
                        && m.getContent() != null && m.getContent().contains("echo: hi"));
        assertTrue(hasToolObservation, "工具结果必须作为 observation 回灌给下一轮模型");
    }

    @Test
    void maxStepsShouldStopInfiniteToolLoop() {
        ScriptedAiProvider provider = new ScriptedAiProvider();
        // 模型每一轮都请求工具，永远不给最终答复 → 必须靠步数上限熔断
        for (int i = 0; i < 10; i++) {
            provider.addReply(new AiReply("", 1, 0,
                    Collections.singletonList(new ToolCall("c" + i, "echo", ECHO_ARGS))));
        }

        CollectingListener listener = runWith(provider, "你好", 3);

        assertEquals(3, provider.callCount(), "达到上限后不应再调用模型");
        assertFalse(listener.errors.isEmpty(), "应触发步数上限错误回调");
        assertTrue(listener.errors.get(0).contains("最大工具调用步数"));
    }

    @Test
    void toolExceptionShouldNotBreakLoop() {
        Tool boom = new Tool() {
            @Override
            public String name() {
                return "boom";
            }

            @Override
            public String description() {
                return "总是抛异常的工具";
            }

            @Override
            public String inputSchema() {
                return "{\"type\":\"object\"}";
            }

            @Override
            public ToolResult execute(ToolContext context) {
                throw new RuntimeException("boom 爆炸");
            }
        };
        ScriptedAiProvider provider = new ScriptedAiProvider();
        provider.addReply(new AiReply("", 3, 0,
                Collections.singletonList(new ToolCall("c1", "boom", "{}"))));
        provider.addReply(new AiReply("恢复正常", 3, 2, null));

        // 不应抛出：工具异常被转成 fail 结果回灌，循环继续
        CollectingListener listener = runWith(provider, "你好", 0, boom, new EchoTool());

        assertEquals(2, provider.callCount());
        assertEquals("恢复正常", listener.done.getContent());
        AgentStep toolResult = listener.steps.stream()
                .filter(s -> s.getKind() == AgentStepKind.TOOL_RESULT)
                .findFirst().orElseThrow();
        assertTrue(toolResult.getContent().contains("boom 爆炸"), "工具异常应作为 observation 回灌");
    }

    @Test
    void mockProviderEndToEndShouldEchoAndFinalize() {
        // 用项目默认的 MockAiProvider + EchoTool 跑通整条链路，验证 wiring 正确。
        // EchoTool 默认不暴露给任何业务会话（避免模型误调空转），这里显式放开 CHAT 以验证工具循环。
        AiProvider provider = new MockAiProvider();
        InMemoryAgentSessionStore store = new InMemoryAgentSessionStore();
        Tool echo = new EchoTool() {
            @Override
            public java.util.Set<AgentSessionType> supportedTypes() {
                return java.util.EnumSet.of(AgentSessionType.CHAT);
            }
        };
        ToolRegistry registry = new ToolRegistry(Collections.singletonList(echo));
        AgentLoop loop = new AgentLoop(provider, registry, store);
        AgentSession session = store.create(1L, AgentSessionType.CHAT, "mock 端到端");
        CollectingListener listener = new CollectingListener();

        loop.run(session, "hello", listener);

        assertEquals(AgentSessionState.WAITING_USER, session.getState());
        assertEquals(2, session.getStepCount(), "mock 一轮应走 2 步：请求工具 + 最终答复");
        assertTrue(listener.done.getContent().contains("已调用工具"));
        assertTrue(listener.done.getContent().contains("echo: hello"),
                "mock 最终答复应引用 echo 工具的返回");
        assertTrue(session.getTotalOutputTokens() > 0, "token 应累计");
    }

    /**
     * 收集循环事件，供断言。
     */
    private static class CollectingListener implements AgentEventListener {
        final List<AgentStep> steps = new ArrayList<>();
        final List<String> deltas = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
        AiReply done;

        @Override
        public void onStep(AgentStep step) {
            steps.add(step);
        }

        @Override
        public void onAnswerDelta(String delta) {
            deltas.add(delta);
        }

        @Override
        public void onError(String message) {
            errors.add(message);
        }

        @Override
        public void onDone(AiReply reply) {
            this.done = reply;
        }

        String joinedDeltas() {
            return String.join("", deltas);
        }
    }
}

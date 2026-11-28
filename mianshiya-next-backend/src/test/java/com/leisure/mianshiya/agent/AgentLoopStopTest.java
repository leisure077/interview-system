package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.ai.ChatMessage;
import com.leisure.mianshiya.ai.ToolCall;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 停止信号：HTTP 停止接口写标记后，Harness 必须在下一步模型调用前收尾，不能再烧模型额度。
 */
class AgentLoopStopTest {

    @Test
    void stopBeforeFirstStepShouldSkipModelCall() {
        ScriptedAiProvider provider = new ScriptedAiProvider();
        InMemoryAgentSessionStore store = new InMemoryAgentSessionStore();
        ToolRegistry registry = new ToolRegistry(Collections.singletonList(new EchoTool()));
        AgentLoop loop = new AgentLoop(provider, registry, store);
        AgentStopService stopService = mock(AgentStopService.class);
        when(stopService.isStopped(anyString())).thenReturn(true);
        ReflectionTestUtils.setField(loop, "stopService", stopService);

        AgentSession session = store.create(1L, AgentSessionType.CHAT, "停止测试");
        RecordingListener listener = new RecordingListener();
        loop.run(session, "你好", listener);

        assertEquals(0, provider.callCount(), "已停止时不应再调用模型");
        assertEquals(AgentSessionState.WAITING_USER, session.getState());
        assertTrue(listener.done.getContent().contains("已停止生成"));
        assertTrue(hasAssistantMessage(session, "已停止生成"), "停止提示要落到会话历史，刷新后仍可见");
    }

    @Test
    void stopShouldBeCheckedBetweenSteps() {
        ScriptedAiProvider provider = new ScriptedAiProvider();
        // 第一步请求工具，正常情况下第二步会再次调用模型
        provider.addReply(new AiReply("", 3, 0,
                Collections.singletonList(new ToolCall("c1", "echo", "{\"text\":\"hi\"}"))));
        provider.addReply(new AiReply("不该被调用", 1, 1, null));

        InMemoryAgentSessionStore store = new InMemoryAgentSessionStore();
        ToolRegistry registry = new ToolRegistry(Collections.singletonList(new EchoTool()));
        AgentLoop loop = new AgentLoop(provider, registry, store);
        AgentStopService stopService = mock(AgentStopService.class);
        AtomicInteger checks = new AtomicInteger();
        when(stopService.isStopped(anyString())).thenAnswer(invocation -> checks.getAndIncrement() >= 1);
        ReflectionTestUtils.setField(loop, "stopService", stopService);

        AgentSession session = store.create(1L, AgentSessionType.CHAT, "步间停止");
        RecordingListener listener = new RecordingListener();
        loop.run(session, "你好", listener);

        assertEquals(1, provider.callCount(), "第一步执行完后收到停止信号，不应再调用模型");
        assertTrue(listener.done.getContent().contains("已停止生成"));
    }

    private boolean hasAssistantMessage(AgentSession session, String content) {
        for (ChatMessage message : session.snapshotMessages()) {
            if (message.getRole() == com.leisure.mianshiya.ai.ChatRole.ASSISTANT
                    && content.equals(message.getContent())) {
                return true;
            }
        }
        return false;
    }

    private static class RecordingListener implements AgentEventListener {

        final List<String> deltas = new ArrayList<>();
        AiReply done;

        @Override
        public void onStep(AgentStep step) {
        }

        @Override
        public void onAnswerDelta(String delta) {
            deltas.add(delta);
        }

        @Override
        public void onError(String message) {
        }

        @Override
        public void onDone(AiReply reply) {
            this.done = reply;
        }
    }
}

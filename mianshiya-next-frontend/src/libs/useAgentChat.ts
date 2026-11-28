"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { message, Modal } from "antd";
import {
  AgentChatMessage,
  AgentSessionDetail,
  AgentStepItem,
  getAgentQuota,
  getAgentSession,
  sendAgentMessage,
  stopAgentSession,
} from "@/libs/agentStream";

/**
 * 复用的 Agent 对话状态机：加载会话详情 + SSE 流式收发 + 停止 + 额度。
 * AiSolve 全屏页与题目页嵌入式面板共用，避免重复实现流式逻辑。
 */
export function useAgentChat(sessionId: string, hintLevel = 0) {
  const [session, setSession] = useState<AgentSessionDetail>();
  const [messages, setMessages] = useState<AgentChatMessage[]>([]);
  const [steps, setSteps] = useState<AgentStepItem[]>([]);
  const [streamingText, setStreamingText] = useState("");
  const [sending, setSending] = useState(false);
  const [loading, setLoading] = useState(false);
  const [remainingTurns, setRemainingTurns] = useState<number>();
  const abortRef = useRef<AbortController>();
  const streamRef = useRef("");

  const load = useCallback(async () => {
    if (!sessionId) {
      return;
    }
    setLoading(true);
    try {
      const detail = await getAgentSession(sessionId);
      setSession(detail);
      setMessages(detail.messages ?? []);
      setSteps(detail.steps ?? []);
    } catch (e) {
      message.error((e as Error).message || "加载会话失败");
    } finally {
      setLoading(false);
    }
  }, [sessionId]);

  useEffect(() => {
    setMessages([]);
    setSteps([]);
    setStreamingText("");
    streamRef.current = "";
    load();
    getAgentQuota()
      .then((q) => setRemainingTurns(q.remainingTurns))
      .catch(() => undefined);
  }, [load]);

  const send = useCallback(
    async (content: string, overrideHint?: number) => {
      if (!sessionId) {
        return;
      }
      const clientMsgId = `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
      setMessages((prev) => [...prev, { role: "USER", content }]);
      setStreamingText("");
      streamRef.current = "";
      setSending(true);
      const controller = new AbortController();
      abortRef.current = controller;
      await sendAgentMessage(
        sessionId,
        { clientMsgId, content, hintLevel: overrideHint ?? hintLevel },
        {
          onDelta: (text) => {
            streamRef.current += text;
            setStreamingText(streamRef.current);
          },
          onStep: (step) => setSteps((prev) => [...prev, step]),
          onDone: async () => {
            setSending(false);
            abortRef.current = undefined;
            setStreamingText("");
            streamRef.current = "";
            await load();
            getAgentQuota()
              .then((q) => setRemainingTurns(q.remainingTurns))
              .catch(() => undefined);
          },
          onFailed: (text) => {
            setSending(false);
            abortRef.current = undefined;
            if (streamRef.current) {
              setMessages((prev) => [...prev, { role: "ASSISTANT", content: streamRef.current }]);
            }
            setStreamingText("");
            message.error(text);
          },
          onQuotaWarning: (text) => {
            setSending(false);
            setStreamingText("");
            streamRef.current = "";
            Modal.warning({ title: "额度不足", content: text });
          },
          onConnectionError: () => {
            setSending(false);
            setStreamingText("");
            message.error("连接中断，请刷新页面后重试");
          },
        },
        controller.signal,
      );
    },
    [sessionId, hintLevel, load],
  );

  const stop = useCallback(async () => {
    try {
      await stopAgentSession(sessionId);
    } catch {
      // 停止标记失败也要中断前端接收
    }
    abortRef.current?.abort();
    abortRef.current = undefined;
    setSending(false);
    if (streamRef.current) {
      setMessages((prev) => [...prev, { role: "ASSISTANT", content: streamRef.current }]);
      setStreamingText("");
    }
    message.info("已停止生成");
  }, [sessionId]);

  return { session, messages, steps, streamingText, sending, loading, remainingTurns, load, send, stop };
}

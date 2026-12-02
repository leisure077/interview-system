"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AgentChatMessage, AgentStepItem, RagHitMeta } from "@/libs/agentStream";
import {
  sessionManager,
  ContextSnapshot,
  makeContextKey,
  SessionState,
} from "@/ai-session/SessionManager";

export interface UseSessionStreamingReturn {
  contextKey: string;
  sessionId: string | null;
  messages: AgentChatMessage[];
  steps: AgentStepItem[];
  streamingText: string;
  sending: boolean;
  ragHits: RagHitMeta[];
  send: (content: string, viewId: string, hintLevel?: number) => Promise<void>;
  stop: () => void;
  newSession: () => Promise<void>;
  loadHistory: () => Promise<AgentChatMessage[]>;
  listHistory: () => Promise<any[]>;
  deleteSession: (sessionId: string) => Promise<void>;
  acquireWriter: (viewId: string) => void;
  releaseWriter: (viewId: string) => void;
  currentWriter: string | null;
}

/**
 * 流式对话 hook —— 封装 SessionManager，输出纯 React state
 * 
 * 修正：useCallback 依赖 contextKey（不是 snapshot），snapshot 用 ref 存
 * 理由：宿主每次渲染传新 snapshot 对象引用，导致所有回调每次新建 → 订阅反复卸载重挂
 */
export function useSessionStreaming(snapshot: ContextSnapshot): UseSessionStreamingReturn {
  const contextKey = useMemo(() => makeContextKey(snapshot), [snapshot]);
  const snapshotRef = useRef(snapshot);
  snapshotRef.current = snapshot;

  const [sessionId, setSessionId] = useState<string | null>(null);
  const [messages, setMessages] = useState<AgentChatMessage[]>([]);
  const [steps, setSteps] = useState<AgentStepItem[]>([]);
  const [streamingText, setStreamingText] = useState("");
  const [sending, setSending] = useState(false);
  const [ragHits, setRagHits] = useState<RagHitMeta[]>([]);
  const [currentWriter, setCurrentWriter] = useState<string | null>(null);

  const sessionRef = useRef<SessionState | null>(null);
  const viewIdRef = useRef<string>("");

  // ---- 订阅 SessionManager（依赖 contextKey）----
  useEffect(() => {
    const unsub = sessionManager.subscribe((state, key) => {
      if (key !== contextKey) return;
      if (!state) {
        sessionRef.current = null;
        setSessionId(null);
        setMessages([]);
        setSteps([]);
        setStreamingText("");
        setSending(false);
        setRagHits([]);
        return;
      }
      sessionRef.current = state;
      setSessionId(state.sessionId);
      setMessages(state.messages);
      setSteps(state.steps);
      setStreamingText(state.streamingText);
      setSending(state.sending);
      setRagHits(state.ragHits);
    });
    return unsub;
  }, [contextKey]);

  // ---- 确保会话存在 ----
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const state = await sessionManager.getOrCreate(snapshotRef.current);
        if (!cancelled) {
          sessionRef.current = state;
          setSessionId(state.sessionId);
          setSteps(state.steps);
        }
      } catch (e) {
        // 后端不可达时不要让 Promise 悬空抛出（会触发 Next 运行时错误遮罩）
        if (!cancelled) {
          console.warn("[ai-session] 创建会话失败，请确认后端服务已启动", e);
        }
      }
    })();
    return () => { cancelled = true; };
  }, [contextKey]);

  // ---- 卸载清理 writer 锁 ----
  useEffect(() => {
    return () => {
      if (viewIdRef.current) {
        sessionManager.releaseWriter(viewIdRef.current);
      }
    };
  }, []);

  // ---- send ----
  const send = useCallback(
    async (content: string, viewId: string, hintLevel?: number) => {
      const key = makeContextKey(snapshotRef.current);
      viewIdRef.current = viewId;
      setCurrentWriter(viewId);
      try {
        await sessionManager.send(key, content, viewId, {
          setMessages: () => setMessages(sessionRef.current?.messages ?? []),
          setSteps: (v) => setSteps(v),
          setStreamingText,
          setSending,
          setRagHits,
        }, hintLevel);
      } catch (e) {
        throw e;
      }
    },
    [contextKey],
  );

  // ---- stop ----
  const stop = useCallback(() => {
    const key = makeContextKey(snapshotRef.current);
    sessionManager.stop(key);
    setSending(false);
  }, [contextKey]);

  // ---- newSession ----
  const newSession = useCallback(async () => {
    await sessionManager.newSession(snapshotRef.current);
  }, [contextKey]);

  // ---- loadHistory ----
  const loadHistory = useCallback(async (): Promise<AgentChatMessage[]> => {
    const sid = sessionRef.current?.sessionId;
    if (!sid) return [];
    const detail = await sessionManager.getSession(sid);
    if (detail.messages) {
      setMessages(detail.messages);
      if (sessionRef.current) {
        sessionRef.current = { ...sessionRef.current, messages: detail.messages };
      }
    }
    if (detail.steps) {
      setSteps(detail.steps);
      if (sessionRef.current) {
        sessionRef.current = { ...sessionRef.current, steps: detail.steps };
      }
    }
    return detail.messages ?? [];
  }, []);

  // ---- listHistory ----
  const listHistory = useCallback(async () => {
    return sessionManager.listHistory(snapshotRef.current.scene);
  }, [contextKey]);

  // ---- deleteSession ----
  const deleteSession = useCallback(async (sid: string) => {
    await sessionManager.deleteSession(sid);
  }, []);

  // ---- writer 锁 ----
  const acquireWriter = useCallback((viewId: string) => {
    const key = makeContextKey(snapshotRef.current);
    sessionManager.acquireWriter(key, viewId);
    viewIdRef.current = viewId;
    setCurrentWriter(viewId);
  }, [contextKey]);

  const releaseWriter = useCallback((viewId: string) => {
    sessionManager.releaseWriter(viewId);
    setCurrentWriter((cur) => (cur === viewId ? null : cur));
  }, []);

  return {
    contextKey,
    sessionId,
    messages,
    steps,
    streamingText,
    sending,
    ragHits,
    send,
    stop,
    newSession,
    loadHistory,
    listHistory,
    deleteSession,
    acquireWriter,
    releaseWriter,
    currentWriter,
  };
}

"use client";

import {
  createSolveSession,
  createChatSession,
  createBankSession,
  getAgentSession,
  listAgentSessions,
  stopAgentSession,
  deleteAgentSession,
  sendAgentMessage,
  AgentChatMessage,
  AgentSessionDetail,
  AgentHistoryType,
  AgentStreamHandlers,
  AgentStepItem,
  RagHitMeta,
  QuestionCardData,
} from "@/libs/agentStream";
import { AiScene } from "@/stores/aiHost";
import store from "@/stores";

/** localStorage 前缀：mianshiya 下按 userId + contextKey 隔离 */
const STORAGE_PREFIX = "msy.ai.session.";

function storageKey(userId: number | string | null | undefined, contextKey: string) {
  const uid = userId ?? "anon";
  return `${STORAGE_PREFIX}${uid}:${contextKey}`;
}

function getCurrentUserId(): number | string | null {
  try {
    const id = store.getState()?.loginUser?.id;
    return id ?? null;
  } catch {
    return null;
  }
}

export interface ContextSnapshot {
  scene: AiScene;
  contextKey: string;
  createdAt: number;
  questionId?: number;
  questionBankId?: number;
  topic?: string;
  hintLevel?: number;
}

export interface SessionState {
  sessionId: string;
  snapshot: ContextSnapshot;
  messages: AgentChatMessage[];
  steps: AgentStepItem[];
  streamingText: string;
  sending: boolean;
  ragHits: RagHitMeta[];
  abortController: AbortController | null;
  pendingRagHits: RagHitMeta[];
  /** 本轮后端下发的题目卡片，done 时追加成 QUESTION_CARD 消息 */
  pendingCards: QuestionCardData[];
}

export function makeContextKey(snapshot: ContextSnapshot): string {
  const parts: string[] = [snapshot.scene];
  switch (snapshot.scene) {
    case "question":
      // L0-L3 多线程隔离：每个 (questionId, hintLevel) 是独立后端 session
      parts.push(`q:${snapshot.questionId ?? "unknown"}`);
      if (typeof snapshot.hintLevel === "number") {
        parts.push(`L${snapshot.hintLevel}`);
      }
      break;
    case "questions":
      parts.push(`bank:${snapshot.questionBankId ?? "list"}`);
      break;
    case "interview":
      parts.push(`interview:${snapshot.topic ?? "general"}`);
      break;
    case "home":
      parts.push("home");
      break;
    case "generic":
      parts.push("generic");
      break;
  }
  return parts.join("|");
}

function sceneToAgentType(scene: AiScene): AgentHistoryType {
  switch (scene) {
    case "question":
      return "SOLVE";
    case "questions":
      return "BANK";
    case "interview":
      return "INTERVIEW";
    case "home":
    case "generic":
    default:
      return "CHAT";
  }
}

class SessionManagerImpl {
  private sessions = new Map<string, SessionState>();
  private activeKey: string | null = null;
  private listeners = new Set<(state: SessionState | null, key: string | null) => void>();
  private writerLock: { contextKey: string; viewId: string } | null = null;

  subscribe(listener: (state: SessionState | null, key: string | null) => void): () => void {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  private emit(key: string | null) {
    const state = key ? this.sessions.get(key) ?? null : null;
    this.listeners.forEach((fn) => fn(state, key));
  }

  async getOrCreate(snapshot: ContextSnapshot): Promise<SessionState> {
    const key = makeContextKey(snapshot);
    const existing = this.sessions.get(key);
    if (existing) {
      this.activeKey = key;
      this.emit(key);
      return existing;
    }

    // ── 持久化恢复优先：localStorage 里有 sessionId → 从后端拉历史 ──
    const storedId = this.readStoredSessionId(key);
    if (storedId) {
      try {
        const detail = await getAgentSession(storedId);
        // 必须是匹配的类型，防止不同 scene 的旧会话串台
        const expectedType = sceneToAgentType(snapshot.scene);
        if (detail?.id && (detail as any).type === expectedType) {
          const restored: SessionState = {
            sessionId: detail.id,
            snapshot,
            messages: detail.messages ?? [],
            steps: detail.steps ?? [],
            streamingText: "",
            sending: false,
            ragHits: [],
            abortController: null,
            pendingRagHits: [],
            pendingCards: [],
          };
          this.sessions.set(key, restored);
          this.activeKey = key;
          this.emit(key);
          return restored;
        }
      } catch {
        // 会话可能已被删 → 清掉脏记录
        this.clearStoredSessionId(key);
      }
    }

    // ── 兜底：新建会话 ──
    const { id: sessionId } = await this.createSessionByScene(snapshot);
    this.writeStoredSessionId(key, sessionId);
    const newState: SessionState = {
      sessionId,
      snapshot,
      messages: [],
      steps: [],
      streamingText: "",
      sending: false,
      ragHits: [],
      abortController: null,
      pendingRagHits: [],
      pendingCards: [],
    };
    this.sessions.set(key, newState);
    this.activeKey = key;
    this.emit(key);
    return newState;
  }

  /** 从 localStorage 读 sessionId（按当前用户隔离） */
  private readStoredSessionId(contextKey: string): string | null {
    try {
      const uid = getCurrentUserId();
      if (!uid) return null;
      return window.localStorage.getItem(storageKey(uid, contextKey)) ?? null;
    } catch {
      return null;
    }
  }

  /** sessionId 写 localStorage */
  private writeStoredSessionId(contextKey: string, sessionId: string) {
    try {
      const uid = getCurrentUserId();
      if (!uid) return;
      window.localStorage.setItem(storageKey(uid, contextKey), sessionId);
    } catch { /* 隐私模式/配额 */ }
  }

  /** 清 localStorage（会话被删/串台） */
  private clearStoredSessionId(contextKey: string) {
    try {
      const uid = getCurrentUserId();
      if (!uid) return;
      window.localStorage.removeItem(storageKey(uid, contextKey));
    } catch { /* ignore */ }
  }

  private async createSessionByScene(snapshot: ContextSnapshot): Promise<{ id: string }> {
    switch (snapshot.scene) {
      case "question":
        return createSolveSession(snapshot.questionId!, snapshot.hintLevel ?? 0);
      case "questions":
        return createBankSession();
      case "interview":
        return createChatSession(snapshot.topic ?? "面试");
      case "home":
      case "generic":
      default:
        return createChatSession();
    }
  }

  async newSession(snapshot: ContextSnapshot): Promise<SessionState> {
    const key = makeContextKey(snapshot);
    const oldState = this.sessions.get(key);
    if (oldState?.abortController) {
      oldState.abortController.abort();
    }
    // 必须先 delete，否则 getOrCreate 命中旧会话直接返回，"新建对话"无效
    this.sessions.delete(key);
    // 同步清 localStorage 旧 key，防止 getOrCreate 又从持久化层把旧 sessionId 捞回来
    this.clearStoredSessionId(key);
    return this.getOrCreate(snapshot);
  }

  async switchTo(snapshot: ContextSnapshot): Promise<SessionState> {
    return this.getOrCreate(snapshot);
  }

  /**
   * 发送消息
   * @param hooks React 组件的 setState 回调（宿主 PanelShell 传入）
   * @param hintLevel 解题提示级别（仅 SOLVE 场景有效，后端 sendAgentMessage payload 支持）
   */
  async send(
    key: string,
    content: string,
    viewId: string,
    hooks: {
      setMessages: (updater: (prev: AgentChatMessage[]) => AgentChatMessage[]) => void;
      setSteps: (v: AgentStepItem[]) => void;
      setStreamingText: (v: string) => void;
      setSending: (v: boolean) => void;
      setRagHits: (v: RagHitMeta[]) => void;
    },
    hintLevel?: number,
  ): Promise<void> {
    const state = this.sessions.get(key);
    if (!state) throw new Error("会话不存在，请先调用 getOrCreate");
    if (state.sending) throw new Error("正在发送中");
    if (this.activeKey !== key) throw new Error("会话已切换，请刷新面板");

    if (this.writerLock && this.writerLock.contextKey === key && this.writerLock.viewId !== viewId) {
      throw new Error("其他视图正在编辑中");
    }

    // 1. 乐观更新 user message
    const clientMsgId = `c_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
    const userMsg: AgentChatMessage = {
      seq: state.messages.length + 1,
      role: "USER",
      content,
    };
    state.messages = [...state.messages, userMsg];
    state.steps = [];
    state.streamingText = "";
    state.sending = true;
    state.pendingRagHits = [];
    state.pendingCards = [];
    this.emit(key);
    hooks.setMessages(() => state.messages);
    hooks.setStreamingText("");
    hooks.setSending(true);
    hooks.setRagHits([]);

    // 2. AbortController
    if (state.abortController) {
      state.abortController.abort();
    }
    const controller = new AbortController();
    state.abortController = controller;

    // 3. SSE 回调（栅栏：每条回调先校验 activeKey）
    const handlers: AgentStreamHandlers = {
      onMeta: () => {},
      onStep: (step) => {
        if (this.activeKey !== key) return;
        state.steps.push(step);
        hooks.setSteps([...state.steps]);
      },
      onRagHits: (hits) => {
        state.pendingRagHits.push(...hits);
        hooks.setRagHits([...state.pendingRagHits]);
      },
      onQuestionCards: (cards) => {
        if (this.activeKey !== key) return;
        state.pendingCards.push(...cards);
      },
      onDelta: (text) => {
        if (this.activeKey !== key) return;
        state.streamingText += text;
        hooks.setStreamingText(state.streamingText);
      },
      onDone: async () => {
        if (this.activeKey !== key) return;

        state.sending = false;
        state.streamingText = "";
        state.ragHits = state.pendingRagHits;
        state.abortController = null;
        hooks.setSending(false);
        hooks.setStreamingText("");
        hooks.setRagHits(state.ragHits);

        // ★ 回查安全屏障：messages 和 steps 一起回查
        const beforeMsgCount = state.messages.length;
        const beforeStepCount = state.steps.length;
        const beforeActive = this.activeKey;
        const beforeSid = state.sessionId;
        try {
          const detail = await getAgentSession(state.sessionId);
          // 回查后校验：会话没变、没被重置、没有新的 user message 被插入更多
          if (
            this.activeKey === beforeActive &&
            state.sessionId === beforeSid &&
            state.messages.length >= beforeMsgCount &&
            state.steps.length >= beforeStepCount
          ) {
            if (detail.messages) {
              state.messages = detail.messages;
              hooks.setMessages(() => state.messages);
            }
            if (detail.steps && detail.steps.length > state.steps.length) {
              state.steps = detail.steps;
              hooks.setSteps([...state.steps]);
            }
          }
        } catch {
          // 回查失败不致命
        }

        // ★ 题目卡片：后端 JSON 已到达 → 作为独立 QUESTION_CARD 消息追加在文本之后
        const cards = state.pendingCards;
        state.pendingCards = [];
        if (cards.length > 0) {
          const cardMessages: AgentChatMessage[] = cards.map((card) => ({
            role: "ASSISTANT",
            type: "QUESTION_CARD",
            questionCard: card,
            content: "",
          }));
          state.messages = [...state.messages, ...cardMessages];
          hooks.setMessages(() => state.messages);
        }

        this.emit(key);
      },
      onFailed: (msg) => {
        if (this.activeKey !== key) return;
        state.sending = false;
        state.abortController = null;
        state.pendingCards = [];
        hooks.setSending(false);
        state.messages = [
          ...state.messages,
          { role: "ASSISTANT", content: `⚠️ ${msg}` },
        ];
        hooks.setMessages(() => state.messages);
        this.emit(key);
      },
      onConnectionError: () => {
        if (this.activeKey !== key) return;
        state.sending = false;
        state.abortController = null;
        state.pendingCards = [];
        hooks.setSending(false);
        state.messages = [
          ...state.messages,
          { role: "ASSISTANT", content: "⚠️ 网络连接中断，请检查网络后重试" },
        ];
        hooks.setMessages(() => state.messages);
        this.emit(key);
      },
    };

    try {
      await sendAgentMessage(state.sessionId, { clientMsgId, content, hintLevel }, handlers, controller.signal);
    } catch {
      if (this.activeKey === key) {
        state.sending = false;
        hooks.setSending(false);
      }
    }
  }

  stop(key: string) {
    const state = this.sessions.get(key);
    if (!state?.abortController) return;
    state.abortController.abort();
    state.abortController = null;
    state.sending = false;
    this.emit(key);
  }

  async listHistory(scene: AiScene): Promise<AgentSessionDetail[]> {
    const type = sceneToAgentType(scene);
    const { records } = await listAgentSessions(1, 50, type);
    return records;
  }

  async getSession(sessionId: string): Promise<AgentSessionDetail> {
    return getAgentSession(sessionId);
  }

  async deleteSession(sessionId: string): Promise<void> {
    await deleteAgentSession(sessionId);
    let foundKey: string | null = null;
    this.sessions.forEach((state, key) => {
      if (state.sessionId === sessionId) {
        if (state.abortController) state.abortController.abort();
        foundKey = key;
      }
    });
    if (foundKey !== null) {
      this.sessions.delete(foundKey);
      this.clearStoredSessionId(foundKey);
      this.emit(foundKey);
    }
  }

  acquireWriter(key: string, viewId: string) {
    this.writerLock = { contextKey: key, viewId };
  }

  releaseWriter(viewId: string) {
    if (this.writerLock && this.writerLock.viewId === viewId) {
      this.writerLock = null;
    }
  }

  getActiveKey() {
    return this.activeKey;
  }

  getState(key: string) {
    return this.sessions.get(key) ?? null;
  }
}

export const sessionManager = new SessionManagerImpl();

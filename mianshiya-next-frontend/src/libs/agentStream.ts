import { resolveBrowserBaseUrl } from "@/libs/request";

/**
 * Agent 会话 / 消息 / 步骤的前端类型（对应后端 VO）。
 */
export interface AgentChatMessage {
  seq?: number;
  role: "USER" | "ASSISTANT" | "SYSTEM" | "TOOL";
  content?: string;
  name?: string;
  toolCallId?: string;
  status?: string;
}

export interface AgentStepItem {
  seq?: number;
  kind: "MODEL" | "TOOL_CALL" | "TOOL_RESULT";
  toolName?: string;
  content?: string;
  costMs?: number;
}

export interface AgentSessionDetail {
  id: string;
  type: string;
  state: string;
  title?: string;
  questionId?: number;
  hintLevel: number;
  provider?: string;
  modelCode?: string;
  totalInputTokens?: number;
  totalOutputTokens?: number;
  messageCount?: number;
  stepCount?: number;
  createTime?: string;
  updateTime?: string;
  /** 最后一条对话消息预览（列表接口返回） */
  preview?: string;
  messages?: AgentChatMessage[];
  steps?: AgentStepItem[];
}

export interface RagHitMeta {
  questionId?: number;
  title?: string;
  chunkType?: string;
  currentQuestion?: boolean;
}

export interface AgentDoneMeta {
  messageId?: number;
  provider?: string;
  modelCode?: string;
  inputTokens?: number;
  outputTokens?: number;
  costMs?: number;
  /** 本轮预检索命中的题库片段（引用来源） */
  ragHits?: RagHitMeta[];
}

export interface AgentStreamHandlers {
  onMeta?: (meta: { sessionId?: string; messageId?: number; traceId?: string }) => void;
  onStep?: (step: AgentStepItem) => void;
  /** 预检索命中早于模型响应到达，可用于即时展示「正在参考 N 条题库片段」 */
  onRagHits?: (hits: RagHitMeta[]) => void;
  onDelta: (text: string) => void;
  onDone: (meta: AgentDoneMeta) => void;
  onFailed: (message: string) => void;
  onQuotaWarning?: (message: string) => void;
  /** 网络层 / HTTP 非 2xx，与业务失败区分 */
  onConnectionError: () => void;
}

const baseUrl = resolveBrowserBaseUrl();

interface BaseResponse<T> {
  code: number;
  data: T;
  message?: string;
}

async function jsonRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${baseUrl}/api${path}`, {
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    ...init,
  });
  if (!response.ok) {
    throw new Error(`请求失败：${response.status}`);
  }
  const body = (await response.json()) as BaseResponse<T>;
  if (body.code === 40100) {
    window.location.href = `/user/login?redirect=${window.location.href}`;
    throw new Error("未登录");
  }
  if (body.code !== 0) {
    throw new Error(body.message ?? "请求失败");
  }
  return body.data;
}

export function createSolveSession(questionId: number, hintLevel = 0, title?: string) {
  return jsonRequest<{ id: string }>("/agent/session", {
    method: "POST",
    body: JSON.stringify({ type: "SOLVE", questionId, hintLevel, title }),
  });
}

export function createChatSession(title?: string) {
  return jsonRequest<{ id: string }>("/agent/session", {
    method: "POST",
    body: JSON.stringify({ type: "CHAT", title }),
  });
}

/**
 * 题库推荐会话：墨师用题库工具检索/建库，结果渲染成可点击卡片
 */
export function createBankSession(title?: string) {
  return jsonRequest<{ id: string }>("/agent/session", {
    method: "POST",
    body: JSON.stringify({ type: "BANK", title: title ?? "题库推荐" }),
  });
}

export function getAgentSession(sessionId: string) {
  return jsonRequest<AgentSessionDetail>(`/agent/session/${sessionId}`);
}

export type AgentHistoryType = "SOLVE" | "INTERVIEW" | "PRACTICE" | "CHAT" | "BANK";

export function listAgentSessions(current = 1, pageSize = 10, type: AgentHistoryType = "SOLVE") {
  return jsonRequest<{ records: AgentSessionDetail[]; total: number }>(
    `/agent/sessions?current=${current}&pageSize=${pageSize}&type=${type}`,
  );
}

export function stopAgentSession(sessionId: string) {
  return jsonRequest<boolean>(`/agent/session/${sessionId}/stop`, { method: "POST" });
}

export function finishAgentSession(sessionId: string, solved: boolean, timeSpentMs: number) {
  return jsonRequest<{ sessionId: string; review: string }>(`/agent/session/${sessionId}/finish`, {
    method: "POST",
    body: JSON.stringify({ solved, timeSpentMs }),
  });
}

export function deleteAgentSession(sessionId: string) {
  return jsonRequest<boolean>(`/agent/session/${sessionId}`, { method: "DELETE" });
}

export function getAgentQuota() {
  return jsonRequest<{
    dailyTurns: number;
    usedTurns: number;
    remainingTurns: number;
    dailyTokens: number;
    usedTokens: number;
    remainingTokens: number;
  }>("/agent/quota");
}

/**
 * 发送消息并消费 SSE 流。
 * <p>
 * 用 fetch + ReadableStream 而不是 EventSource：对话消息是 POST，EventSource 只支持 GET，
 * 且断线会自动重连 —— 重连等于重复生成、重复扣额度。
 * 返回 AbortController 的 abort 方法，用于「停止」按钮。
 */
export async function sendAgentMessage(
  sessionId: string,
  payload: { clientMsgId: string; content: string; hintLevel?: number },
  handlers: AgentStreamHandlers,
  signal?: AbortSignal,
): Promise<void> {
  let response: Response;
  try {
    response = await fetch(`${baseUrl}/api/agent/session/${sessionId}/message`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
      body: JSON.stringify(payload),
      signal,
    });
  } catch (e) {
    if (!(e instanceof DOMException && e.name === "AbortError")) {
      handlers.onConnectionError();
    }
    return;
  }
  if (!response.ok || !response.body) {
    handlers.onConnectionError();
    return;
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder("utf-8");
  let buffer = "";
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) {
        break;
      }
      buffer += decoder.decode(value, { stream: true });
      let boundary = buffer.indexOf("\n\n");
      while (boundary >= 0) {
        const frame = buffer.slice(0, boundary);
        buffer = buffer.slice(boundary + 2);
        dispatchFrame(frame, handlers);
        boundary = buffer.indexOf("\n\n");
      }
    }
    if (buffer.trim()) {
      dispatchFrame(buffer, handlers);
    }
  } catch (e) {
    if (!(e instanceof DOMException && e.name === "AbortError")) {
      handlers.onConnectionError();
    }
  }
}

function dispatchFrame(frame: string, handlers: AgentStreamHandlers) {
  let event = "message";
  const dataLines: string[] = [];
  for (const rawLine of frame.split("\n")) {
    const line = rawLine.trimEnd();
    if (line.startsWith("event:")) {
      event = line.slice("event:".length).trim();
    } else if (line.startsWith("data:")) {
      dataLines.push(line.slice("data:".length).trimStart());
    }
  }
  if (dataLines.length === 0) {
    return;
  }
  let data: any;
  try {
    data = JSON.parse(dataLines.join("\n"));
  } catch {
    // 单帧解析失败只丢这一帧，不打断整段输出
    return;
  }
  switch (event) {
    case "meta":
      handlers.onMeta?.(data);
      break;
    case "step":
      handlers.onStep?.(data as AgentStepItem);
      break;
    case "rag":
      handlers.onRagHits?.(data.ragHits ?? []);
      break;
    case "delta":
      handlers.onDelta(data.delta ?? "");
      break;
    case "done":
      handlers.onDone(data as AgentDoneMeta);
      break;
    case "failed":
      handlers.onFailed(data.message ?? "生成失败");
      break;
    case "quota_warning":
      handlers.onQuotaWarning?.(data.message ?? "额度不足");
      break;
    default:
      break;
  }
}

import { resolveBrowserBaseUrl } from "@/libs/request";

/**
 * 专项练习（AI 面试官）接口层。
 *
 * 专项练习是独立于「悬浮解题 AI」的智能体：解题 AI 绑定题目、走 SOLVE 提示分级；
 * 专项练习 AI 绑定练习主题（自我介绍 / 项目介绍 / 押题等），以面试官身份提问、点评、追问。
 *
 * 后端对应 AgentSessionType.PRACTICE + POST /practice/start；
 * 对话仍复用 /agent/session/{id}/message 的 SSE 通道。
 */

export type PracticeMode = "TOPIC" | "PREDICT";

export interface PracticeStartRequest {
  mode: PracticeMode;
  /** 主题编码（TOPIC 模式，服务端白名单 key） */
  topicKey: string;
  /** 岗位 / 公司 / JD（PREDICT 模式） */
  context?: string;
}

export interface PracticeStartResult {
  sessionId: string;
  mode?: string;
  topicKey?: string;
  topicTitle?: string;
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

export function startPracticeSession(req: PracticeStartRequest): Promise<PracticeStartResult> {
  return jsonRequest<PracticeStartResult>("/practice/start", {
    method: "POST",
    body: JSON.stringify(req),
  });
}

/**
 * 会话说出第一句话，触发 AI 面试官首轮回答：
 * TOPIC 模式给出考察点并出第一题；PREDICT 模式直接产出押题清单。
 * 人设与输出格式由后端 PracticePrompt 装配，这里只负责开场。
 */
export function buildPracticeOpening(mode: PracticeMode): string {
  return mode === "PREDICT" ? "请根据我提供的岗位信息生成面试押题" : "开始练习";
}

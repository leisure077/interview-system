import { resolveBrowserBaseUrl } from "@/libs/request";

/**
 * AI 模拟面试接口层。
 * <p>
 * 问答复用 agent 的 SSE 通道（sendAgentMessage）；这里只补面试特有的
 * 开题 / 进度 / 报告三个接口。语音层（ASR/TTS）是纯前端 I/O 适配层，
 * 与后端契约无关——文字接口即语音接口。
 */

export interface InterviewStartResult {
  sessionId: string;
  position: string;
  questionIds: number[];
  questionTitles: string[];
  roundsPerQuestion: number;
  /** 本场面试结合的简历文件名（未上传则为空） */
  resumeFileName?: string;
}

/** 简历解析结果：text 已归一化并截断 */
export interface ResumeParseResult {
  fileName: string;
  charCount: number;
  truncated: boolean;
  text: string;
}

export type InterviewPhase = "OPENING" | "QUESTIONING" | "FINISHED";

export interface InterviewState {
  sessionId: string;
  position: string;
  phase: InterviewPhase;
  questionIndex: number;
  roundInQuestion: number;
  questionCount: number;
  answeredCount: number;
  totalAnswers: number;
  allAnswered: boolean;
  currentQuestionId?: number;
  currentQuestionTitle?: string;
}

export interface InterviewReport {
  id: number;
  sessionId: string;
  position?: string;
  score?: number;
  reportContent?: string;
  provider?: string;
  modelCode?: string;
  inputTokens?: number;
  outputTokens?: number;
  createTime?: string;
}

interface BaseResponse<T> {
  code: number;
  data: T;
  message?: string;
}

const baseUrl = resolveBrowserBaseUrl();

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

/**
 * 解析简历文件（PDF / Word docx / TXT / Markdown）→ 纯文本。
 * 只解析不落原文件；返回的 text 由开题接口快照进面试计划。
 */
export async function parseResume(file: File): Promise<ResumeParseResult> {
  const formData = new FormData();
  formData.append("file", file);
  const response = await fetch(`${baseUrl}/api/interview/resume/parse`, {
    method: "POST",
    credentials: "include",
    body: formData,
  });
  if (!response.ok) {
    throw new Error(`简历上传失败：${response.status}`);
  }
  const body = (await response.json()) as BaseResponse<ResumeParseResult>;
  if (body.code === 40100) {
    window.location.href = `/user/login?redirect=${window.location.href}`;
    throw new Error("未登录");
  }
  if (body.code !== 0) {
    throw new Error(body.message ?? "简历解析失败");
  }
  return body.data;
}

export function startInterview(
  position: string,
  questionCount: number,
  tags?: string[],
  resume?: { text: string; fileName: string },
): Promise<InterviewStartResult> {
  return jsonRequest<InterviewStartResult>("/interview/start", {
    method: "POST",
    body: JSON.stringify({
      position,
      questionCount,
      tags,
      resumeText: resume?.text,
      resumeFileName: resume?.fileName,
    }),
  });
}

export function getInterviewState(sessionId: string): Promise<InterviewState> {
  return jsonRequest<InterviewState>(`/interview/${sessionId}/state`);
}

export function getInterviewReport(sessionId: string): Promise<InterviewReport | null> {
  return jsonRequest<InterviewReport | null>(`/interview/${sessionId}/report`);
}

export interface InterviewReportHandlers {
  onDelta: (text: string) => void;
  onDone: (meta: { reportId?: number; score?: number; replayed?: boolean; provider?: string }) => void;
  onFailed: (message: string) => void;
  onConnectionError: () => void;
}

/**
 * 流式生成 / 回放面试报告（POST + SSE，事件：meta / delta / done / failed）。
 * 返回 abort 方法，与 sendAgentMessage 的中止语义一致。
 */
export async function streamInterviewReport(
  sessionId: string,
  handlers: InterviewReportHandlers,
  signal?: AbortSignal,
): Promise<void> {
  let response: Response;
  try {
    response = await fetch(`${baseUrl}/api/interview/${sessionId}/report`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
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
        dispatchReportFrame(buffer.slice(0, boundary), handlers);
        buffer = buffer.slice(boundary + 2);
        boundary = buffer.indexOf("\n\n");
      }
    }
    if (buffer.trim()) {
      dispatchReportFrame(buffer, handlers);
    }
  } catch (e) {
    if (!(e instanceof DOMException && e.name === "AbortError")) {
      handlers.onConnectionError();
    }
  }
}

export interface ResumeAnalysisHandlers {
  onDelta: (text: string) => void;
  onDone: (meta: { provider?: string; modelCode?: string; charCount?: number }) => void;
  onFailed: (message: string) => void;
  onConnectionError: () => void;
}

/**
 * 流式简历分析（开题前诊断）：POST + SSE，事件 meta / delta / done / failed。
 * 与面试报告同一条通道形态，流式渲染即可。
 */
async function streamSsePost(
  path: string,
  body: unknown,
  handlers: ResumeAnalysisHandlers,
  signal?: AbortSignal,
): Promise<void> {
  let response: Response;
  try {
    response = await fetch(`${baseUrl}/api${path}`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
      body: JSON.stringify(body),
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
        dispatchResumeAnalysisFrame(buffer.slice(0, boundary), handlers);
        buffer = buffer.slice(boundary + 2);
        boundary = buffer.indexOf("\n\n");
      }
    }
    if (buffer.trim()) {
      dispatchResumeAnalysisFrame(buffer, handlers);
    }
  } catch (e) {
    if (!(e instanceof DOMException && e.name === "AbortError")) {
      handlers.onConnectionError();
    }
  }
}

/** 开题页可选的简历预分析（不进入面试，仅提前看诊断） */
export function streamResumeAnalysis(
  resumeText: string,
  position: string,
  handlers: ResumeAnalysisHandlers,
  signal?: AbortSignal,
): Promise<void> {
  return streamSsePost("/interview/resume/analyze", { resumeText, position }, handlers, signal);
}

/**
 * 面试开场白：进入房间时调用，一次输出「结合简历的诊断 + 第一题」。
 * 幂等：已生成过会回放已有内容。
 */
export function streamInterviewOpening(
  sessionId: string,
  handlers: ResumeAnalysisHandlers,
  signal?: AbortSignal,
): Promise<void> {
  return streamSsePost(`/interview/${sessionId}/opening`, {}, handlers, signal);
}

function dispatchResumeAnalysisFrame(frame: string, handlers: ResumeAnalysisHandlers) {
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
    // 单帧解析失败只丢这一帧
    return;
  }
  switch (event) {
    case "delta":
      handlers.onDelta(data.delta ?? "");
      break;
    case "done":
      handlers.onDone(data);
      break;
    case "failed":
      handlers.onFailed(data.message ?? "简历分析失败");
      break;
    default:
      break;
  }
}

function dispatchReportFrame(frame: string, handlers: InterviewReportHandlers) {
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
    // 单帧解析失败只丢这一帧
    return;
  }
  switch (event) {
    case "delta":
      handlers.onDelta(data.delta ?? "");
      break;
    case "done":
      handlers.onDone(data);
      break;
    case "failed":
      handlers.onFailed(data.message ?? "报告生成失败");
      break;
    default:
      break;
  }
}

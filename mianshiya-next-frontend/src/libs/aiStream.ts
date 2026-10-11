import { resolveBrowserBaseUrl } from "@/libs/request";

/**
 * 流式结束时后端给的讲解元信息（与 QuestionAiAnalysisVO 对应）
 */
export interface AiExplainMeta {
  id?: string;
  questionId?: string;
  provider?: string;
  modelCode?: string;
  content?: string;
  inputTokens?: number;
  outputTokens?: number;
  costMs?: number;
}

export interface AiStreamHandlers {
  onDelta: (text: string) => void;
  onDone: (meta: AiExplainMeta) => void;
  onFailed: (message: string) => void;
  /**
   * 连接层错误（非 200、断网、后端没起）。
   * 业务失败不走这里，走 onFailed —— 两者混在一个事件里就再也分不清了。
   */
  onConnectionError: () => void;
}

/**
 * 订阅某道题的 AI 讲解流。返回关闭函数，组件卸载或题目切换时必须调用。
 * <p>
 * 用 EventSource 而不是 fetch：这段响应是服务端一条条事件往下推的，
 * fetch 要自己切 SSE 帧，EventSource 天生就是干这个的，而且自带断线重连。
 * 代价是只支持 GET，所以后端接口也做成 GET；另外它拿不到响应状态码和业务 code，
 * 所以登录态必须在调用前判断好。
 */
export function openAiExplainStream(questionId: number, handlers: AiStreamHandlers): () => void {
  const url = `${resolveBrowserBaseUrl()}/api/question/ai/explain/stream?questionId=${questionId}`;
  // withCredentials：讲解要认登录态，跨端口也必须把 Cookie 带上
  const source = new EventSource(url, { withCredentials: true });

  source.addEventListener("delta", (event: MessageEvent) => {
    try {
      const payload = JSON.parse(event.data);
      handlers.onDelta(payload.delta ?? "");
    } catch {
      // 单帧解析失败不能打断整段输出，丢一块比整段停掉好
    }
  });

  source.addEventListener("done", (event: MessageEvent) => {
    let meta: AiExplainMeta = {};
    try {
      meta = JSON.parse(event.data);
    } catch {
      // 元信息拿不到只影响成本展示，正文已经推完了
    }
    source.close();
    handlers.onDone(meta);
  });

  source.addEventListener("failed", (event: MessageEvent) => {
    let message = "讲解生成失败，请稍后重试";
    try {
      message = JSON.parse(event.data).message ?? message;
    } catch {
      // 用默认文案
    }
    source.close();
    handlers.onFailed(message);
  });

  source.onerror = () => {
    // EventSource 默认会自动重连，讲解这种一次性流不该重连（重连等于又生成一次），直接断干净
    source.close();
    handlers.onConnectionError();
  };

  return () => source.close();
}

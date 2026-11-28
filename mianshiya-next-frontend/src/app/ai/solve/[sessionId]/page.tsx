"use client";

import { useParams } from "next/navigation";
import AiSolve from "@/components/AiSolve";

/**
 * AI 陪练对话页：会话 id 从路由读取，组件内部负责拉详情、SSE 流式对话与工具时间线。
 */
export default function AiSolveSessionPage() {
  const params = useParams<{ sessionId: string }>();
  const sessionId = String(params?.sessionId ?? "");
  if (!sessionId) {
    return <div style={{ padding: 24 }}>会话不存在</div>;
  }
  return <AiSolve sessionId={sessionId} />;
}

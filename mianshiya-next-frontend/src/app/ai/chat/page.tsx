"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { Spin } from "antd";
import { createChatSession, getAgentSession } from "@/libs/agentStream";

/**
 * 菜单「AI 对话」落地页：同一标签页内复用最近一次 CHAT 会话（sessionStorage），
 * 没有则新建，然后跳转到通用对话页 /ai/solve/[sessionId]。
 */
export default function AiChatLandingPage() {
  const router = useRouter();

  useEffect(() => {
    let cancelled = false;
    const go = async () => {
      let id = sessionStorage.getItem("ai:chat:last") ?? "";
      if (id) {
        try {
          const detail = await getAgentSession(id);
          // provider 在会话创建时落库；历史 mock 会话不会因后端切换而自动变真实
          if (detail.provider === "mock") {
            id = "";
          }
        } catch {
          id = "";
        }
      }
      if (!id) {
        try {
          id = (await createChatSession("AI 对话")).id;
        } catch {
          return;
        }
        if (!cancelled && id) {
          sessionStorage.setItem("ai:chat:last", id);
        }
      }
      if (!cancelled && id) {
        router.push(`/ai/solve/${id}`);
      }
    };
    go();
    return () => {
      cancelled = true;
    };
  }, [router]);

  return (
    <div style={{ padding: 64, textAlign: "center" }}>
      <Spin tip="正在进入 AI 对话…" size="large" />
    </div>
  );
}

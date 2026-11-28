"use client";

import { useEffect, useRef, useState } from "react";
import { Card, Segmented, Space, Tag, Typography, message } from "antd";
import { RobotOutlined } from "@ant-design/icons";
import Link from "next/link";
import MessageList from "@/components/AiSolve/MessageList";
import Composer from "@/components/AiSolve/Composer";
import HintLevelSelect from "@/components/AiSolve/HintLevelSelect";
import { useAgentChat } from "@/libs/useAgentChat";
import { createChatSession, createSolveSession, getAgentSession } from "@/libs/agentStream";

type Mode = "SOLVE" | "CHAT";

const storageKey = (questionId: number, mode: Mode) => `ai:q:${questionId}:${mode}`;

/**
 * 进入 SOLVE 模式后自动发送的第一条引导：让 AI 先给 L1 级别的解题思路提示，
 * 不直接给答案 —— 这就是题目页「自动展现 AI 解题指引」。
 */
const AUTO_GUIDANCE =
  "我正在准备这道面试题。请先给我解题思路的引导提示（L1 级别，不要直接给出完整答案），我会一步步思考后再向你确认。";

interface Props {
  questionId: number;
}

/**
 * 题目详情页内嵌的 AI 面板：
 *  - 默认「解题指引」模式：自动建 SOLVE 会话并发送引导提示，流式展示 AI 指引；
 *  - 可切换到「用户对话」模式：建 CHAT 会话，自由问答，上下文不绑定题目。
 * 会话 id 按 (题目, 模式) 缓存在 localStorage，刷新页面不重复建会话。
 */
export default function QuestionAiPanel({ questionId }: Props) {
  const [mode, setMode] = useState<Mode>("SOLVE");
  const [sessionId, setSessionId] = useState<string>("");
  const [hintLevel, setHintLevel] = useState(1);
  const autoSentRef = useRef(false);

  const chat = useAgentChat(sessionId, hintLevel);

  // 模式切换 / 首次挂载：解析或创建对应类型的会话
  useEffect(() => {
    let cancelled = false;
    setSessionId("");
    autoSentRef.current = false;
    const stored =
      typeof window !== "undefined" ? window.localStorage.getItem(storageKey(questionId, mode)) : null;

    const ensure = async () => {
      let id = stored ?? "";
      if (id) {
        // 校验会话仍存在、属于当前用户且不是历史 mock 会话；否则新建真实模型会话
        try {
          const detail = await getAgentSession(id);
          if (detail.provider === "mock") {
            id = "";
          }
        } catch {
          id = "";
        }
      }
      if (!id) {
        try {
          id =
            mode === "SOLVE"
              ? (await createSolveSession(questionId, 1)).id
              : (await createChatSession(`题目 ${questionId} 对话`)).id;
          if (!cancelled) {
            localStorage.setItem(storageKey(questionId, mode), id);
          }
        } catch (e) {
          message.error((e as Error).message || "创建会话失败");
          return;
        }
      }
      if (!cancelled) {
        setSessionId(id);
      }
    };
    ensure();
    return () => {
      cancelled = true;
    };
  }, [questionId, mode]);

  // SOLVE 模式：会话就绪且尚无任何消息时，自动发送一次解题指引
  useEffect(() => {
    if (mode !== "SOLVE" || !sessionId || autoSentRef.current) {
      return;
    }
    if (chat.loading || chat.sending) {
      return;
    }
    if ((chat.messages ?? []).length > 0) {
      autoSentRef.current = true;
      return;
    }
    autoSentRef.current = true;
    chat.send(AUTO_GUIDANCE, 1);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [mode, sessionId, chat.loading, chat.sending, chat.messages]);

  return (
    <Card
      style={{ marginTop: 16 }}
      title={
        <Space wrap>
          <RobotOutlined style={{ color: "#1677ff" }} />
          <span>AI 助手</span>
          <Segmented
            value={mode}
            onChange={(v) => setMode(v as Mode)}
            options={[
              { label: "解题指引", value: "SOLVE" },
              { label: "用户对话", value: "CHAT" },
            ]}
          />
          {chat.session?.provider && <Tag color="purple">{chat.session.provider}</Tag>}
          {chat.session?.modelCode && <Tag>{chat.session.modelCode}</Tag>}
        </Space>
      }
      extra={
        sessionId ? (
          <Link href={`/ai/solve/${sessionId}`} target="_blank" rel="noreferrer">
            新页面打开 ↗
          </Link>
        ) : null
      }
    >
      <Space direction="vertical" size={12} style={{ width: "100%" }}>
        {mode === "SOLVE" && (
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <HintLevelSelect value={hintLevel} onChange={setHintLevel} disabled={chat.sending} />
            {typeof chat.remainingTurns === "number" && (
              <Typography.Text type="secondary">今日剩余 {chat.remainingTurns} 轮</Typography.Text>
            )}
          </div>
        )}
        <MessageList
          messages={chat.messages}
          streamingText={chat.streamingText}
          sending={chat.sending}
          emptyText={mode === "CHAT" ? "发条消息开始对话吧" : "正在生成解题指引…"}
          thinkingText={mode === "CHAT" ? "墨师正在组织语言" : "墨师正在翻看这道题"}
        />
        <Composer sending={chat.sending} onSend={chat.send} onStop={chat.stop} />
      </Space>
    </Card>
  );
}

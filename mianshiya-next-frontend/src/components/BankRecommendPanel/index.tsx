"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { Button, Card, Tag, Typography, message } from "antd";
import { BookOutlined, RobotOutlined, ThunderboltOutlined } from "@ant-design/icons";
import MoShi from "@/components/AiAssistant/MoShi";
import MessageList from "@/components/AiSolve/MessageList";
import Composer from "@/components/AiSolve/Composer";
import { AgentChatMessage, AgentStepItem, createBankSession, getAgentSession } from "@/libs/agentStream";
import { useAgentChat } from "@/libs/useAgentChat";
import { getLoginUserUsingGet } from "@/api/userController";
import "./bank.css";

const { Paragraph } = Typography;

const QUICK_PROMPTS = [
  "推荐几个 Java 后端题库",
  "算法题从哪开始练？",
  "帮我建一个「我的错题本」",
];

interface BankCard {
  id: number | string;
  title: string;
  description?: string;
  questionCount?: number;
  url?: string;
}

/**
 * 从工具返回步骤里提取题库卡片：list 返回 items 数组，get/create 返回单个对象。
 * 只认题库类工具，避免把别的工具输出误渲染成卡片。
 */
function extractCards(steps: AgentStepItem[]): BankCard[] {
  const cards: BankCard[] = [];
  const seen = new Set<string>();
  for (const step of steps) {
    if (step.kind !== "TOOL_RESULT" || !step.toolName || !step.toolName.includes("question_bank")) {
      continue;
    }
    let data: any;
    try {
      data = JSON.parse(step.content ?? "");
    } catch {
      continue;
    }
    const list = Array.isArray(data?.items) ? data.items : [data];
    for (const item of list) {
      if (!item?.id) {
        continue;
      }
      const key = String(item.id);
      if (seen.has(key)) {
        continue;
      }
      seen.add(key);
      cards.push({
        id: item.id,
        title: item.title ?? "未命名题库",
        description: item.description,
        questionCount: item.questionCount,
        url: item.url ?? `/bank/${item.id}`,
      });
    }
  }
  return cards.slice(-6);
}

/**
 * 正文里的题库路径对用户没有意义：入口统一由下方卡片按钮承担。
 * 这里把 Markdown 链接降级成纯文本、把裸 /bank/{id} 去掉，避免把内部路径直接暴露给用户。
 */
function sanitizeBankText(text?: string) {
  if (!text) {
    return text;
  }
  return text
    .replace(/\[([^\]]+)\]\(\/bank\/\d+\)/g, "$1")
    .replace(/["'“”]?\/bank\/\d+["'“”]?/g, "")
    .replace(/[ \t]+$/gm, "")
    .replace(/\(\s*\)/g, "");
}

/**
 * 题目大全右侧的「墨师 · 题库推荐」面板：
 * - 打开页面即渲染（不建会话、不请求模型），发第一条消息时才接通远端；
 * - 未登录显示登录引导；
 * - 工具返回的题库渲染成可点击卡片，一键进入 /bank/{id}。
 */
export default function BankRecommendPanel() {
  const [loggedIn, setLoggedIn] = useState<boolean>();
  const [sessionId, setSessionId] = useState("");
  /** 已确认发出、等待会话接通后再发送的首条消息 */
  const [pendingText, setPendingText] = useState("");
  const [connecting, setConnecting] = useState(false);

  const chat = useAgentChat(sessionId);
  const cards = useMemo(() => extractCards(chat.steps), [chat.steps]);

  const displayMessages = useMemo<AgentChatMessage[]>(() => {
    const cleaned = chat.messages.map((item) =>
      item.role === "ASSISTANT" ? { ...item, content: sanitizeBankText(item.content) } : item,
    );
    return pendingText ? [...cleaned, { role: "USER", content: pendingText }] : cleaned;
  }, [chat.messages, pendingText]);

  // 只做一次轻量登录态判断，不建会话、不连模型
  useEffect(() => {
    let cancelled = false;
    getLoginUserUsingGet()
      .then((res) => {
        if (!cancelled) {
          setLoggedIn(Boolean(res?.data?.id));
        }
      })
      .catch(() => {
        if (!cancelled) {
          setLoggedIn(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  // 登录态确认后：只有从历史页带入 ?session= 才续聊，其余情况一律开新对话
  useEffect(() => {
    if (loggedIn !== true) {
      return;
    }
    let cancelled = false;
    const resumeId = new URLSearchParams(window.location.search).get("session");
    if (!resumeId) {
      return;
    }
    getAgentSession(resumeId)
      .then((detail) => {
        if (!cancelled && detail?.id && detail.type === "BANK") {
          setSessionId(detail.id);
        }
      })
      .catch(() => {
        /* 会话不存在/不属于当前用户：保持新对话 */
      });
    return () => {
      cancelled = true;
    };
  }, [loggedIn]);

  // 会话接通（历史加载完成）后，把首条消息发出去
  useEffect(() => {
    if (!pendingText || !sessionId || chat.loading) {
      return;
    }
    if (chat.session?.id !== sessionId) {
      return;
    }
    const text = pendingText;
    setPendingText("");
    setConnecting(false);
    chat.send(text);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pendingText, sessionId, chat.loading, chat.session, chat.send]);

  const handleSend = async (text: string) => {
    const content = text.trim();
    if (!content || chat.sending || connecting) {
      return;
    }
    if (sessionId) {
      chat.send(content);
      return;
    }
    // 首条消息才接通远端：直接新建会话（每次进入页面都是新对话，旧对话在「对话历史」里）
    setConnecting(true);
    try {
      const id = (await createBankSession()).id;
      setPendingText(content);
      setSessionId(id);
    } catch (e) {
      setConnecting(false);
      message.error((e as Error).message || "连接墨师失败，请稍后重试");
    }
  };

  const busy = chat.sending || connecting;

  return (
    <Card className="bank-panel" bordered={false}>
      <div className="bank-panel-head">
        <span className="bank-panel-avatar">
          <MoShi mood={busy ? "thinking" : "idle"} size={44} />
        </span>
        <div className="bank-panel-title">
          <div className="bank-panel-name">
            墨师 · 题库推荐 <Tag className="bank-panel-tag">AI</Tag>
          </div>
          <div className="bank-panel-sub">说说你的方向，帮你挑库或建库</div>
        </div>
      </div>

      {loggedIn === false ? (
        <div className="bank-panel-login">
          <RobotOutlined className="bank-panel-login-icon" />
          <Paragraph className="bank-panel-login-text">
            登录后可以让墨师按你的岗位推荐题库，也能帮你建一个专属错题本。
          </Paragraph>
          <Link href="/user/login?redirect=/questions">
            <Button type="primary" block>
              登录后使用 AI 推荐
            </Button>
          </Link>
        </div>
      ) : (
        <>
          <div className="bank-panel-body">
            <MessageList
              messages={displayMessages}
              streamingText={chat.streamingText}
              sending={busy}
              emptyText="想练什么方向？告诉我，墨师帮你挑题库"
              thinkingText={connecting ? "墨师正在接通" : "墨师正在翻题库"}
            />
            {cards.length > 0 && (
              <div className="bank-cards">
                <div className="bank-cards-title">推荐题库</div>
                {cards.map((card) => (
                  <div className="bank-card" key={String(card.id)}>
                    <span className="bank-card-icon">
                      <BookOutlined />
                    </span>
                    <div className="bank-card-copy">
                      <div className="bank-card-title" title={card.title}>
                        {card.title}
                      </div>
                      <div className="bank-card-meta">
                        {typeof card.questionCount === "number" ? `${card.questionCount} 道题` : "题库"}
                        {card.description ? ` · ${card.description}` : ""}
                      </div>
                    </div>
                    <Link href={card.url ?? `/bank/${card.id}`}>
                      <Button type="primary" size="small">
                        进入题库
                      </Button>
                    </Link>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="bank-panel-quick">
            {QUICK_PROMPTS.map((prompt) => (
              <button
                key={prompt}
                type="button"
                className="bank-quick-item"
                disabled={busy}
                onClick={() => handleSend(prompt)}
              >
                <ThunderboltOutlined /> {prompt}
              </button>
            ))}
          </div>

          <div className="bank-panel-foot">
            <Composer sending={chat.sending} disabled={busy} onSend={handleSend} onStop={chat.stop} />
            {typeof chat.remainingTurns === "number" && (
              <div className="bank-panel-quota">今日剩余 {chat.remainingTurns} 轮</div>
            )}
          </div>
        </>
      )}
    </Card>
  );
}

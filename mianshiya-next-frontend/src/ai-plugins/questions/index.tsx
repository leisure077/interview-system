"use client";

import { useMemo } from "react";
import Link from "next/link";
import MoShi from "@/components/AiAssistant/MoShi";
import { AiPlugin, AiPluginRenderProps } from "@/ai-plugins/types";
import { ContextSnapshot } from "@/ai-session/SessionManager";
import { RouteContext } from "@/ai-host/useRouteContext";
import { AgentStepItem } from "@/libs/agentStream";

/** 从 TOOL_RESULT steps 里提取题库卡片 */
function extractBankCards(steps: AgentStepItem[]) {
  const cards: { id: number | string; title: string; description?: string; questionCount?: number; url: string }[] = [];
  const seen = new Set<string>();
  for (const step of steps) {
    if (step.kind !== "TOOL_RESULT" || !step.toolName || !step.toolName.includes("question_bank")) continue;
    let data: any;
    try { data = JSON.parse(step.content ?? ""); } catch { continue; }
    const list = Array.isArray(data?.items) ? data.items : [data];
    for (const item of list) {
      if (!item?.id) continue;
      const key = String(item.id);
      if (seen.has(key)) continue;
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

const QUICK_PROMPTS = [
  { text: "推荐几个 Java 后端题库", icon: "☕" },
  { text: "算法题从哪开始练？", icon: "🧮" },
  { text: "帮我建一个「我的错题本」", icon: "📒" },
];

/**
 * 题库插件 —— 接管 /questions 和 /bank/:id 页面。
 */
export const questionsPlugin: AiPlugin = {
  scene: "questions",
  title: "墨师 · 题库推荐",
  bubbleText: "不知道练什么方向？我帮你挑题库 🎯",
  systemPrompt: "",

  matches(pathname) {
    if (pathname === "/questions" || pathname === "/questions/") return true;
    return /^\/bank\/\d+\/?$/.test(pathname);
  },

  onRouteChange(ctx: RouteContext): ContextSnapshot | null {
    const questionBankId = ctx.questionBankId;
    const contextKey = questionBankId ? `bank:${questionBankId}` : "bank:list";
    return {
      scene: "questions",
      contextKey,
      questionBankId,
      createdAt: Date.now(),
    };
  },

  quickActions: [
    { label: "推荐几个 Java 后端题库", action: { type: "send", text: "推荐几个 Java 后端题库" } },
    { label: "算法题从哪开始练？", action: { type: "send", text: "算法题从哪开始练？" } },
    { label: "帮我建一个「我的错题本」", action: { type: "send", text: "帮我建一个「我的错题本」" } },
  ],

  render: (props) => <QuestionsPluginView {...props} />,
};

export default questionsPlugin;

function QuestionsPluginView(props: AiPluginRenderProps) {
  const { messages, steps, streamingText, send } = props;
  const isEmpty = messages.length === 0 && !streamingText;
  const cards = useMemo(() => extractBankCards(steps), [steps]);

  // ═══ 空状态：居中头像 + 标题 + 副标题 + 卡片按钮 ═══
  if (isEmpty) {
    return (
      <div className="plugin-empty">
        <div className="plugin-empty-avatar">
          <MoShi mood="idle" size={68} />
        </div>
        <div className="plugin-empty-title">你好，我是墨师</div>
        <div className="plugin-empty-sub">
          你的 AI 题库推荐官。告诉我你想练什么，我帮你挑题库 🎯
        </div>
        <div className="plugin-empty-quicks">
          {QUICK_PROMPTS.map((item) => (
            <button
              key={item.text}
              type="button"
              className="plugin-quick-btn"
              onClick={() => send(item.text)}
            >
              <span className="plugin-quick-icon">{item.icon}</span>
              <span className="plugin-quick-text">{item.text}</span>
              <span className="plugin-quick-arrow">→</span>
            </button>
          ))}
        </div>
      </div>
    );
  }

  // ═══ 有消息后：题库卡片 + 底部快捷指令 ═══
  return (
    <>
      {cards.length > 0 && (
        <div className="plugin-cards-wrap">
          <div className="plugin-cards-title">推荐题库</div>
          <div className="plugin-cards-grid">
            {cards.map((card) => (
              <Link key={String(card.id)} href={card.url} className="plugin-card">
                <div className="plugin-card-head">
                  <span className="plugin-card-dot" />
                  <span className="plugin-card-title">{card.title}</span>
                </div>
                <div className="plugin-card-meta">
                  {typeof card.questionCount === "number" ? `${card.questionCount} 道题` : "题库"}
                  {card.description ? ` · ${card.description}` : ""}
                </div>
                <span className="plugin-card-enter">进入题库 →</span>
              </Link>
            ))}
          </div>
        </div>
      )}

      <div className="plugin-quicks-inline">
        {QUICK_PROMPTS.map((item) => (
          <button
            key={item.text}
            type="button"
            className="plugin-quick-chip"
            onClick={() => send(item.text)}
          >
            <span>{item.icon}</span> {item.text}
          </button>
        ))}
      </div>
    </>
  );
}

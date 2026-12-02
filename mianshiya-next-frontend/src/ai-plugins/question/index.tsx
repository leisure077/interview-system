"use client";

import { useEffect, useRef } from "react";
import { useDispatch } from "react-redux";
import { setQuestionLevel } from "@/stores/aiHost";
import MoShi from "@/components/AiAssistant/MoShi";
import { AiPlugin, AiPluginRenderProps } from "@/ai-plugins/types";
import { ContextSnapshot, sessionManager } from "@/ai-session/SessionManager";
import { RouteContext } from "@/ai-host/useRouteContext";

const LEVELS = [0, 1, 2, 3] as const;

const HINT_LABEL: Record<number, string> = {
  0: "只提示",
  1: "给思路",
  2: "关键步骤",
  3: "看讲解",
};

function buildGuidance(level: number) {
  return `我正在准备这道面试题。请给我 L${level} 级别的解题引导（${HINT_LABEL[level] ?? "给思路"}，不要直接给出完整答案），我会一步步思考后再向你确认。`;
}

export const questionPlugin: AiPlugin = {
  scene: "question",
  title: "墨师 · 解题引导",
  bubbleText: "同学，这道题卡在哪一步？我陪你拆开看 🔍",
  systemPrompt:
    "你是墨师，AI 陪练助手。用户正在做题，你要：\n" +
    "1. 一步步引导思路，不直接给完整答案\n" +
    "2. 每次只提示一个思考方向，让用户自己走下去\n" +
    "3. 如果用户明确说不会，再把提示等级提高\n" +
    "4. 语气要耐心、鼓励",

  matches(pathname) {
    return /^\/question\/\d+\/?$/.test(pathname) || /^\/bank\/\d+\/question\/\d+\/?$/.test(pathname);
  },

  onRouteChange(ctx: RouteContext): ContextSnapshot | null {
    return {
      scene: "question",
      contextKey: ctx.questionBankId ? `q:${ctx.questionBankId}:${ctx.questionId}` : `q:${ctx.questionId}`,
      questionId: ctx.questionId,
      questionBankId: ctx.questionBankId,
      createdAt: Date.now(),
    };
  },

  quickActions: [
    { label: "继续下一步引导", action: { type: "send", text: "继续下一步引导" } },
    { label: "这一步没懂，再细讲", action: { type: "send", text: "这一步没懂，再细讲" } },
    { label: "给我一道同类题练练", action: { type: "send", text: "给我一道同类题练练" } },
  ],

  renderContentHeader: (props) => <QuestionLevelTabs {...props} />,
  render: (props) => <QuestionPluginView {...props} />,
};

export default questionPlugin;

// ═══════════════════════════════════════════════════════════════
// 顶部常驻 Tab 栏：L0 | L1 | L2 | L3（多线程切换）
// - 每个等级是独立后端 session（contextKey 带 L{n}），切换无缝恢复历史
// - 首次打开绝不自动发请求；只有用户点击等级且该线程为空时，才补发一次引导
// - viewHidden（用户清空了视图）时不发，防止误触
// ═══════════════════════════════════════════════════════════════

function QuestionLevelTabs(props: AiPluginRenderProps) {
  const dispatch = useDispatch();
  const activeLevel = props.activeLevel ?? 0;
  // 用户点击等级后记录的待发送级别；首次打开为 null，不会触发任何请求
  const pendingLevelRef = useRef<number | null>(null);
  const sendingRef = useRef(false);

  useEffect(() => {
    const pending = pendingLevelRef.current;
    if (pending === null || pending !== activeLevel) return;
    if (props.viewHidden || props.sending || sendingRef.current) return;
    // 等待目标线程的会话真正建好再发，避免发到上一个等级的 session
    const targetState = sessionManager.getState(props.contextKey);
    if (!targetState) return;
    if (targetState.messages.length > 0) {
      // 该线程已有历史，只切换展示，不重复发引导
      pendingLevelRef.current = null;
      return;
    }
    pendingLevelRef.current = null;
    sendingRef.current = true;
    props
      .send(buildGuidance(pending), pending)
      .catch(() => {})
      .finally(() => {
        sendingRef.current = false;
      });
  }, [
    activeLevel,
    props.contextKey,
    props.sessionId,        // 目标等级会话创建完成后要重新尝试发送
    props.messages.length,  // 切到新等级后消息清空也要重新判断
    props.streamingText,
    props.viewHidden,
    props.sending,
  ]);

  const handleTab = (lv: number) => {
    if (props.sending || sendingRef.current) return;
    // 目标线程已有历史则只切换；空线程则点完补发一次该等级引导
    const targetKey = props.contextKey.replace(/L\d+$/, `L${lv}`);
    const targetState = sessionManager.getState(targetKey);
    const targetEmpty = !targetState || targetState.messages.length === 0;

    // 点的是当前等级：Redux 值不变不会触发 effect，这里直接发
    if (targetEmpty && targetKey === props.contextKey && props.sessionId) {
      dispatch(setQuestionLevel(lv)); // 若视图被清空过，这里顺便恢复显示
      sendingRef.current = true;
      props
        .send(buildGuidance(lv), lv)
        .catch(() => {})
        .finally(() => {
          sendingRef.current = false;
        });
      return;
    }

    pendingLevelRef.current = targetEmpty ? lv : null;
    dispatch(setQuestionLevel(lv)); // Redux 驱动 → 宿主重建 snapshot → contextKey 切换 → 恢复/创建该等级 session
  };

  return (
    <div className="q-level-tabs">
      {LEVELS.map((lv) => (
        <button
          key={lv}
          type="button"
          className={`q-level-tab ${activeLevel === lv ? "active" : ""}`}
          onClick={() => handleTab(lv)}
          disabled={props.sending}
        >
          <span className="q-level-tab-k">L{lv}</span>
          <span className="q-level-tab-v">{HINT_LABEL[lv]}</span>
        </button>
      ))}
    </div>
  );
}

// ═══════════════════════════════════════════════════════════════
// 主渲染：空状态 / 有消息后的快捷 chip
// ═══════════════════════════════════════════════════════════════

const QUICK_PROMPTS = [
  { text: "继续下一步引导", icon: "➡️" },
  { text: "这一步没懂，再细讲", icon: "🤔" },
  { text: "给我一道同类题练练", icon: "📝" },
];

function QuestionPluginView(props: AiPluginRenderProps) {
  const { messages, streamingText, send, activeLevel } = props;
  const isEmpty = messages.length === 0 && !streamingText;
  const level = activeLevel ?? 0;

  // 快捷提问带上当前激活等级（多线程隔离：发到当前等级的 session）
  const sendQuick = (text: string) => send(text, level);

  if (isEmpty) {
    // 初始预设对话：只有介绍 + 预设提问，不自动发任何请求
    return (
      <div className="plugin-intro">
        <div className="plugin-intro-row">
          <span className="plugin-intro-avatar">
            <MoShi mood="idle" size={26} />
          </span>
          <div className="plugin-intro-bubble">
            我是墨师，你的解题助手。我可以陪你拆解思路、定位卡点、推荐同类题。
            选择上方的 L0-L3 提示级别，或点下面的问题开始吧。
          </div>
        </div>
        <div className="plugin-quicks-inline plugin-intro-quicks">
          {QUICK_PROMPTS.map((item) => (
            <button
              key={item.text}
              type="button"
              className="plugin-quick-chip"
              onClick={() => sendQuick(item.text)}
            >
              <span>{item.icon}</span> {item.text}
            </button>
          ))}
        </div>
      </div>
    );
  }

  return (
    <div className="plugin-quicks-inline" style={{ borderTop: "1px solid #eef1f7", marginTop: 8 }}>
      {QUICK_PROMPTS.map((item) => (
        <button
          key={item.text}
          type="button"
          className="plugin-quick-chip"
          onClick={() => sendQuick(item.text)}
        >
          <span>{item.icon}</span> {item.text}
        </button>
      ))}
    </div>
  );
}

"use client";

import { useEffect, useRef, MouseEvent as ReactMouseEvent } from "react";
import { useRouter } from "next/navigation";
import { Empty } from "antd";
import { UserOutlined } from "@ant-design/icons";
import MdViewer from "@/components/MdViewer";
import MoShi from "@/components/AiAssistant/MoShi";
import { AgentChatMessage } from "@/libs/agentStream";
import QuestionCardMessage from "./QuestionCardMessage";

export interface MessageListProps {
  messages: AgentChatMessage[];
  streamingText: string;
  sending: boolean;
  emptyText?: string;
  thinkingText?: string;
}

/**
 * 统一消息列表
 * - USER 消息右对齐（墨师形象不显示）
 * - ASSISTANT 消息左对齐（墨师形象 + MdViewer 渲染 Markdown）
 * - TOOL / SYSTEM 消息过滤（避免糊工具原始输出到用户脸）
 * - 空内容的 ASSISTANT 消息（模型只调工具没出字）过滤，避免空气泡
 *
 * 滚动锚定机制（核心）：
 * 1. 自动跟随只在 stickRef=true 时执行；
 * 2. 用户向上滚轮 → stickRef=false，自动跟随立即解绑；
 * 3. 用户回到底部 ≤ 80px → 防抖 100ms 二次确认后恢复 stickRef=true；
 * 4. 程序滚动（每次 useEffect 里强制 scrollTop）前打 programmaticScrollRef 标记，
 *    120ms 内忽略 scroll 事件的 gap 判定 → 避免自己滚自己把 stickRef 弄 false；
 * 5. 新发送（sending=true 边沿）强制 stickRef=true 并立即滚到底。
 */
export default function MessageList(props: MessageListProps) {
  const { messages, streamingText, sending, emptyText, thinkingText } = props;
  const router = useRouter();

  const listRef = useRef<HTMLDivElement>(null);
  /** 是否吸附底部：用户上滚后置 false，回底后恢复 */
  const stickRef = useRef(true);
  /** 程序滚动标记：scrollTop 由代码设时，抑制 120ms 内的 gap 判定 */
  const programmaticScrollRef = useRef(false);
  /** sending 状态的 previous 值，用于捕捉"开始发送"的边沿 */
  const prevSendingRef = useRef(false);
  /** 防抖恢复定时器 */
  const restoreTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  /** 从 listRef 向上找真正的滚动容器（overflowY: auto/scroll） */
  const getScrollContainer = () => {
    const el = listRef.current;
    if (!el) return null;
    let parent = el.parentElement;
    while (parent) {
      const { overflowY } = window.getComputedStyle(parent);
      if (overflowY === "auto" || overflowY === "scroll") {
        return parent;
      }
      parent = parent.parentElement;
    }
    return null;
  };

  /** 计算距底部距离 */
  const gapToBottom = (container: HTMLElement) =>
    container.scrollHeight - container.scrollTop - container.clientHeight;

  /** 程序滚到底部（带标记，抑制误判） */
  const scrollToBottomProgrammatic = () => {
    const container = getScrollContainer();
    if (!container) return;
    programmaticScrollRef.current = true;
    container.scrollTop = container.scrollHeight;
    // 120ms 后清标记，足够覆盖 scroll 事件的异步回调
    setTimeout(() => {
      programmaticScrollRef.current = false;
    }, 120);
  };

  // ------ 滚动容器监听挂载 ------
  useEffect(() => {
    const container = getScrollContainer();
    if (!container) return;

    const handleScroll = () => {
      // 程序滚动触发的 scroll 事件忽略（120ms 抑制窗口）
      if (programmaticScrollRef.current) return;

      const gap = gapToBottom(container);
      if (gap > 80) {
        // 用户上滚明显 → 立即解绑自动跟随
        stickRef.current = false;
        // 清掉可能 pending 的恢复定时器
        if (restoreTimerRef.current) {
          clearTimeout(restoreTimerRef.current);
          restoreTimerRef.current = null;
        }
      } else {
        // 用户接近底部 → 防抖 100ms 二次确认后恢复
        if (restoreTimerRef.current) return; // 已有 pending 的就不再起
        restoreTimerRef.current = setTimeout(() => {
          // 二次确认：防抖窗口内 gap 仍 < 80
          const g = gapToBottom(container);
          if (g < 80) {
            stickRef.current = true;
          }
          restoreTimerRef.current = null;
        }, 100);
      }
    };

    container.addEventListener("scroll", handleScroll, { passive: true });
    return () => container.removeEventListener("scroll", handleScroll);
  }, []);

  // ------ 内容变更时：只在 stickRef=true 才跟随 ------
  useEffect(() => {
    if (!stickRef.current) return;
    scrollToBottomProgrammatic();
  }, [messages, streamingText, sending]);

  // ------ 发送边沿：强制进入跟随模式 ------
  useEffect(() => {
    if (sending && !prevSendingRef.current) {
      stickRef.current = true;
      if (restoreTimerRef.current) {
        clearTimeout(restoreTimerRef.current);
        restoreTimerRef.current = null;
      }
      // 下一帧再滚，确保新消息 DOM 已挂载
      requestAnimationFrame(() => scrollToBottomProgrammatic());
    }
    prevSendingRef.current = sending;
  }, [sending]);

  const visible = messages.filter((m) => {
    if (m.role === "USER") return true;
    if (m.role !== "ASSISTANT") return false;
    // 结构化题目卡片消息 content 为空，但必须渲染
    if (m.type === "QUESTION_CARD" && m.questionCard) return true;
    return (m.content ?? "").trim().length > 0;
  });

  /**
   * 拦截 Markdown 内的站内链接（如 [题目标题](/question/123)），走 SPA 跳转，
   * 避免整页刷新丢失对话状态。
   */
  const handleMarkdownClick = (e: ReactMouseEvent<HTMLDivElement>) => {
    const anchor = (e.target as HTMLElement).closest("a");
    if (!anchor) return;
    const href = anchor.getAttribute("href");
    if (!href || !href.startsWith("/")) return;
    e.preventDefault();
    router.push(href);
  };

  if (visible.length === 0 && !streamingText && !sending) {
    return <Empty description={emptyText ?? "发条消息开始对话吧"} />;
  }

  return (
    <div className="ai-shell-msg-list" ref={listRef}>
      {visible.map((msg, i) => {
        const isUser = msg.role === "USER";
        const isCard = msg.type === "QUESTION_CARD" && !!msg.questionCard;
        return (
          <div
            key={`${msg.seq ?? i}-${msg.role}-${isCard ? msg.questionCard!.id : ""}`}
            className={`ai-shell-msg-row ${isUser ? "is-user" : "is-assistant"}`}
          >
            {!isUser && (
              <span className="ai-shell-msg-avatar ai-shell-msg-avatar-assistant" aria-hidden>
                <MoShi mood="idle" size={26} />
              </span>
            )}
            {isCard ? (
              <QuestionCardMessage card={msg.questionCard!} />
            ) : (
              <div className="ai-shell-msg-bubble" onClick={isUser ? undefined : handleMarkdownClick}>
                {isUser ? (
                  <p className="ai-shell-msg-user-text">{msg.content}</p>
                ) : (
                  <MdViewer value={msg.content ?? ""} />
                )}
              </div>
            )}
            {isUser && (
              <span className="ai-shell-msg-avatar ai-shell-msg-avatar-user" aria-hidden>
                <UserOutlined />
              </span>
            )}
          </div>
        );
      })}

      {(streamingText || sending) && (
        <div className="ai-shell-msg-row is-assistant">
          <span className="ai-shell-msg-avatar ai-shell-msg-avatar-assistant" aria-hidden>
            <MoShi mood={streamingText ? "speaking" : "thinking"} size={26} />
          </span>
          <div className="ai-shell-msg-bubble">
            {streamingText ? (
              <MdViewer value={streamingText} />
            ) : (
              <span className="ai-shell-msg-thinking">
                {thinkingText ?? "墨师正在整理思路"}
                <span className="ai-shell-msg-dots" aria-hidden>
                  <i />
                  <i />
                  <i />
                </span>
              </span>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

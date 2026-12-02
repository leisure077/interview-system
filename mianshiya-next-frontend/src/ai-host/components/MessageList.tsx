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
 * - 新消息 / 流式输出时自动滚底部（如果用户没手动上滚）
 */
export default function MessageList(props: MessageListProps) {
  const { messages, streamingText, sending, emptyText, thinkingText } = props;
  const router = useRouter();

  const listRef = useRef<HTMLDivElement>(null);
  const stickRef = useRef(true);

  useEffect(() => {
    if (!stickRef.current) return;
    const el = listRef.current;
    if (!el) return;
    let parent = el.parentElement;
    while (parent) {
      const { overflowY } = window.getComputedStyle(parent);
      if (overflowY === "auto" || overflowY === "scroll") {
        parent.scrollTop = parent.scrollHeight;
        return;
      }
      parent = parent.parentElement;
    }
  }, [messages, streamingText, sending]);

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
    <div
      className="ai-shell-msg-list"
      ref={listRef}
      onScroll={() => {
        const el = listRef.current;
        if (!el) return;
        let parent = el.parentElement;
        while (parent) {
          const { overflowY } = window.getComputedStyle(parent);
          if (overflowY === "auto" || overflowY === "scroll") {
            const gap = parent.scrollHeight - parent.scrollTop - parent.clientHeight;
            stickRef.current = gap < 80;
            return;
          }
          parent = parent.parentElement;
        }
      }}
    >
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

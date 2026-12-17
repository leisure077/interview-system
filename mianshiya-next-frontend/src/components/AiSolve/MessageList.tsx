"use client";

import { Empty } from "antd";
import { UserOutlined } from "@ant-design/icons";
import { useEffect, useRef } from "react";
import MoShi from "@/components/AiAssistant/MoShi";
import MdViewer from "@/components/MdViewer";
import { AgentChatMessage } from "@/libs/agentStream";
import { stripPromptFence } from "@/utils/promptText";
import "./message.css";

interface Props {
  messages: AgentChatMessage[];
  streamingText: string;
  sending: boolean;
  emptyText?: string;
  /** 等待首个增量时的角色化提示，例如「墨师正在翻看题解」 */
  thinkingText?: string;
}

/**
 * 对话消息气泡：用户右侧、助手左侧，助手内容用 MdViewer 渲染 Markdown。
 * 助手头像统一用站内「墨师」形象，等待首个 token 时显示带角色语气的短句，而不是生硬的「生成中」。
 * TOOL 消息不直接展示（工具调用走时间线），避免把工具原始输出糊到用户脸上。
 *
 * 滚动锚定机制（核心）：
 * 1. 自动跟随只在 stickRef=true 时执行；
 * 2. 用户向上滚轮 → stickRef=false，自动跟随立即解绑；
 * 3. 用户回到底部 ≤ 80px → 防抖 100ms 二次确认后恢复 stickRef=true；
 * 4. 程序滚动前打 programmaticScrollRef 标记，120ms 内忽略 scroll 事件的 gap 判定；
 * 5. 新发送（sending=true 边沿）强制 stickRef=true 并立即滚到底。
 */
const MessageList = ({ messages, streamingText, sending, emptyText, thinkingText }: Props) => {
  const listRef = useRef<HTMLDivElement>(null);
  /** 是否吸附底部：用户上滚后置 false，回底后恢复 */
  const stickRef = useRef(true);
  /** 程序滚动标记：抑制 120ms 内的 gap 判定，避免自己滚自己误触发 */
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
    setTimeout(() => {
      programmaticScrollRef.current = false;
    }, 120);
  };

  // ------ 滚动容器监听挂载 ------
  useEffect(() => {
    const container = getScrollContainer();
    if (!container) return;

    const handleScroll = () => {
      if (programmaticScrollRef.current) return;

      const gap = gapToBottom(container);
      if (gap > 80) {
        stickRef.current = false;
        if (restoreTimerRef.current) {
          clearTimeout(restoreTimerRef.current);
          restoreTimerRef.current = null;
        }
      } else {
        if (restoreTimerRef.current) return;
        restoreTimerRef.current = setTimeout(() => {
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
      requestAnimationFrame(() => scrollToBottomProgrammatic());
    }
    prevSendingRef.current = sending;
  }, [sending]);

  // 空内容的助手消息（模型只请求了工具、尚未出字的那一轮）不渲染，避免对话里出现空气泡
  const visible = messages.filter((m) => {
    if (m.role === "USER") {
      return true;
    }
    if (m.role !== "ASSISTANT") {
      return false;
    }
    return (m.content ?? "").trim().length > 0;
  });
  if (visible.length === 0 && !streamingText && !sending) {
    return <Empty description={emptyText ?? "发条消息开始对话吧"} />;
  }
  return (
    <div className="ai-chat-list" ref={listRef}>
      {visible.map((message, index) => {
        const isUser = message.role === "USER";
        return (
          <div
            key={`${message.seq ?? index}-${message.role}`}
            className={`ai-chat-row ${isUser ? "is-user" : "is-assistant"}`}
          >
            {!isUser && (
              <span className="ai-chat-avatar ai-chat-avatar-assistant" aria-hidden>
                <MoShi mood="idle" size={26} />
              </span>
            )}
            <div className="ai-chat-bubble">
              {isUser ? (
                <p className="ai-chat-user-text">{message.content}</p>
              ) : (
                <MdViewer value={stripPromptFence(message.content ?? "")} />
              )}
            </div>
            {isUser && (
              <span className="ai-chat-avatar ai-chat-avatar-user" aria-hidden>
                <UserOutlined />
              </span>
            )}
          </div>
        );
      })}
      {(streamingText || sending) && (
        <div className="ai-chat-row is-assistant">
          <span className="ai-chat-avatar ai-chat-avatar-assistant" aria-hidden>
            <MoShi mood={streamingText ? "speaking" : "thinking"} size={26} />
          </span>
          <div className="ai-chat-bubble">
            {streamingText ? (
              <MdViewer value={stripPromptFence(streamingText)} />
            ) : (
              <span className="ai-chat-thinking">
                {thinkingText ?? "墨师正在整理思路"}
                <span className="ai-chat-thinking-dots" aria-hidden>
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
};

export default MessageList;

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
 */
const MessageList = ({ messages, streamingText, sending, emptyText, thinkingText }: Props) => {
  const listRef = useRef<HTMLDivElement>(null);
  /** 是否吸附在底部：用户手动上滚查看历史后置 false，滚回底部自动恢复 */
  const stickRef = useRef(true);

  // 新消息 / 流式输出时仅在「原本就在底部」才跟随，避免和用户向上滚动抢控制权
  useEffect(() => {
    if (!stickRef.current) {
      return;
    }
    const node = listRef.current;
    if (!node) {
      return;
    }
    let parent = node.parentElement;
    while (parent) {
      const { overflowY } = window.getComputedStyle(parent);
      if (overflowY === "auto" || overflowY === "scroll") {
        parent.scrollTop = parent.scrollHeight;
        return;
      }
      parent = parent.parentElement;
    }
  }, [messages, streamingText, sending]);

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
    <div
      className="ai-chat-list"
      ref={listRef}
      onScroll={() => {
        const node = listRef.current;
        if (!node) {
          return;
        }
        let parent = node.parentElement;
        while (parent) {
          const { overflowY } = window.getComputedStyle(parent);
          if (overflowY === "auto" || overflowY === "scroll") {
            stickRef.current = parent.scrollHeight - parent.scrollTop - parent.clientHeight < 80;
            return;
          }
          parent = parent.parentElement;
        }
      }}
    >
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

"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Button, Popconfirm } from "antd";
import { ClearOutlined, CloseOutlined, HistoryOutlined, PlusOutlined } from "@ant-design/icons";
import MoShi from "@/components/AiAssistant/MoShi";
import Composer from "@/ai-host/components/Composer";
import MessageList from "@/ai-host/components/MessageList";
import { PanelForm, AiScene } from "@/stores/aiHost";
import { AgentChatMessage } from "@/libs/agentStream";
import "./styles/panel-shell.css";

const DRAWER_WIDTH_DEFAULT = 380;

export interface PanelShellProps {
  title?: string;
  scene: AiScene;
  form?: PanelForm;
  mood?: "idle" | "thinking" | "speaking" | "celebrate" | "sleeping";
  sending?: boolean;

  messages: AgentChatMessage[];
  streamingText: string;
  emptyText?: string;
  thinkingText?: string;

  onSend: (content: string) => void;
  onStop: () => void;
  /** 创建全新会话（清空当前对话 + 重置 sessionId） */
  onNewSession?: () => void;
  /** 清空当前面板对话（等同 onNewSession，但按钮只在有消息时启用） */
  onClearCurrent?: () => void;
  onShowHistory?: () => void;
  /** drawer / fullscreen 形态的关闭回调（embedded 不显示关闭按钮） */
  onClose?: () => void;

  children?: React.ReactNode;
  contentHeader?: React.ReactNode;
  composerSlot?: React.ReactNode;
  /** 输入框 placeholder（可随激活等级动态变化） */
  placeholder?: string;
  /** 为 true 时，header 的"清空"按钮不弹 Popconfirm，由宿主 onClearCurrent 自行弹 A/B 选项 */
  suppressClearPopconfirm?: boolean;
}

export default function PanelShell(props: PanelShellProps) {
  const {
    title = "墨师",
    scene,
    form: formProp,
    sending = false,
    messages,
    streamingText,
    emptyText,
    thinkingText,
    onSend,
    onStop,
    onNewSession,
    onClearCurrent,
    onShowHistory,
    onClose,
    children,
    contentHeader,
    composerSlot,
    placeholder,
    suppressClearPopconfirm,
  } = props;

  const [drawerWidth, setDrawerWidth] = useState(DRAWER_WIDTH_DEFAULT);
  const isResizingRef = useRef(false);

  // --- 从 context 读 Redux 状态（用通用 import，避免循环依赖） ---
  // PanelForm 由宿主 AiHostLayout 直接传入，不在这里 dispatch

  const finalForm = formProp ?? "drawer";
  const mood = props.mood ?? "idle";

  // ---- ESC 关闭 ----
  useEffect(() => {
    const handler = (e: KeyboardEvent) => {
      if (e.key === "Escape" && finalForm !== "embedded") {
        // 触发 onStop 作为兜底（宿主如果没提供 close 就啥也不做）
        // 实际关闭由宿主 dispatch setPanelOpen(false)
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [finalForm]);

  // ---- 拖拽改宽度（drawer 形态） ----
  useEffect(() => {
    const onMove = (e: MouseEvent) => {
      if (!isResizingRef.current) return;
      const w = window.innerWidth - e.clientX;
      setDrawerWidth(Math.min(Math.max(w, 280), 640));
    };
    const onUp = () => {
      isResizingRef.current = false;
      document.body.style.cursor = "";
      document.body.style.userSelect = "";
    };
    window.addEventListener("mousemove", onMove);
    window.addEventListener("mouseup", onUp);
    return () => {
      window.removeEventListener("mousemove", onMove);
      window.removeEventListener("mouseup", onUp);
    };
  }, []);

  // ---- 宿主动作（宿主通过 props 传入，不自己 dispatch Redux） ----
  // openPanel / closePanel / setPanelForm 由宿主注入

  // ---- 决定内容区渲染策略 ----
  // 空状态：children（插件的空状态 UI）完全替代 MessageList
  // 有消息：MessageList 永远渲染 + children 作为额外装饰插在上方
  const isReallyEmpty = messages.length === 0 && !streamingText && !sending;
  const messageList = (
    <MessageList
      messages={messages}
      streamingText={streamingText}
      sending={sending}
      emptyText={emptyText}
      thinkingText={thinkingText}
    />
  );

  // ---- 渲染 embedded ----
  if (finalForm === "embedded") {
    return (
      <div className={`ai-shell form-${finalForm}`}>
        <PanelShellHeader
          title={title}
          scene={scene}
          form={finalForm}
          onNewSession={onNewSession}
          onShowHistory={onShowHistory}
          onClearCurrent={onClearCurrent}
          suppressClearPopconfirm={suppressClearPopconfirm}
          onClose={undefined}
          hasMessages={messages.length > 0 || !!streamingText}
        />
        {contentHeader ? (
          <div className="ai-shell-content-header">{contentHeader}</div>
        ) : null}
        <div className="ai-shell-content">
          {isReallyEmpty ? (
            children ?? messageList
          ) : (
            <>
              {messageList}
              {children}
            </>
          )}
        </div>
        <div className="ai-shell-footer">
          {composerSlot ?? (
            <Composer sending={sending} onSend={onSend} onStop={onStop} placeholder={placeholder} />
          )}
        </div>
      </div>
    );
  }

  // drawer / fullscreen —— 宿主决定何时显示（panelOpen）
  return (
    <div className={`ai-shell-mask ai-shell-mask-${finalForm}`}>
      <div
        className={`ai-shell form-${finalForm}`}
        style={
          finalForm === "drawer"
            ? { width: drawerWidth, height: "100vh" }
            : undefined
        }
      >
        {finalForm === "drawer" && (
          <div
            className="ai-shell-resize-handle"
            onMouseDown={() => {
              isResizingRef.current = true;
              document.body.style.cursor = "col-resize";
              document.body.style.userSelect = "none";
            }}
            title="拖拽调整宽度"
          />
        )}

        <PanelShellHeader
          title={title}
          scene={scene}
          form={finalForm}
          onNewSession={onNewSession}
          onShowHistory={onShowHistory}
          onClearCurrent={onClearCurrent}
          suppressClearPopconfirm={suppressClearPopconfirm}
          onClose={onClose}
          hasMessages={messages.length > 0 || !!streamingText}
        />

        {contentHeader ? (
          <div className="ai-shell-content-header">{contentHeader}</div>
        ) : null}
        <div className="ai-shell-content">
          {isReallyEmpty ? (
            children ?? messageList
          ) : (
            <>
              {messageList}
              {children}
            </>
          )}
        </div>

        <div className="ai-shell-footer">
          {composerSlot ?? (
            <Composer sending={sending} onSend={onSend} onStop={onStop} placeholder={placeholder} />
          )}
        </div>
      </div>
    </div>
  );
}

// ---- Header ----

interface HeaderProps {
  title: string;
  scene: AiScene;
  form: PanelForm;
  onNewSession?: () => void;
  onShowHistory?: () => void;
  onClearCurrent?: () => void;
  /** 有消息时才显示"清空"按钮（避免空状态下也能点） */
  hasMessages: boolean;
  /** drawer / fullscreen 才传；embedded 不传 */
  onClose?: () => void;
  /** 为 true 时不弹 Popconfirm，由宿主自行处理清空确认（如 question 场景的 A/B 选项） */
  suppressClearPopconfirm?: boolean;
}

function PanelShellHeader(props: HeaderProps) {
  const { title, form, onNewSession, onShowHistory, onClearCurrent, onClose, hasMessages, suppressClearPopconfirm } = props;
  const showClose = form !== "embedded" && !!onClose;

  const clearButton = (
    <Button size="small" icon={<ClearOutlined />} onClick={onClearCurrent}>
      清空
    </Button>
  );

  return (
    <div className="ai-shell-header">
      <div className="ai-shell-header-left">
        <MoShi mood="idle" size={28} />
        <span className="ai-shell-header-title">{title}</span>
      </div>
      <div className="ai-shell-header-right">
        {onClearCurrent && hasMessages &&
          (suppressClearPopconfirm ? (
            clearButton
          ) : (
            <Popconfirm
              title="清空当前对话？"
              description="将只删除本页面的聊天记录并开启新对话，不影响其他题目和题库的记录。"
              okText="清空"
              cancelText="取消"
              okButtonProps={{ danger: false }}
              onConfirm={onClearCurrent}
              placement="bottomRight"
              zIndex={3000}
              getPopupContainer={() => document.body}
            >
              {clearButton}
            </Popconfirm>
          ))}
        {onNewSession && (
          <Button size="small" icon={<PlusOutlined />} onClick={onNewSession}>
            新会话
          </Button>
        )}
        {onShowHistory && (
          <Button size="small" icon={<HistoryOutlined />} onClick={onShowHistory}>
            历史
          </Button>
        )}
        {showClose && (
          <Button
            size="small"
            type="text"
            icon={<CloseOutlined />}
            onClick={onClose}
            aria-label="关闭"
          />
        )}
      </div>
    </div>
  );
}

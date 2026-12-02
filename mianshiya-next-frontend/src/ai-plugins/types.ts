"use client";

import { ReactNode } from "react";
import { AiScene, PanelForm } from "@/stores/aiHost";
import { ContextSnapshot } from "@/ai-session/SessionManager";

export interface AiPlugin {
  scene: AiScene;
  matches: (pathname: string) => boolean;
  preferredForm?: PanelForm;
  title: string;
  /** 悬浮球 hover 气泡里显示的引导文案，可选。不填则宿主按 scene 回退默认 */
  bubbleText?: string;
  systemPrompt: string | ((ctx: any) => string);
  onRouteChange?: (ctx: any) => ContextSnapshot | null;
  quickActions?: QuickAction[];
  /** 内容区主渲染（空状态替代 MessageList，有消息时在 MessageList 下方） */
  render: (props: AiPluginRenderProps) => ReactNode;
  /** 常驻在内容区顶部的区域（如 HintLevelSelect），所有状态都显示 */
  renderContentHeader?: (props: AiPluginRenderProps) => ReactNode;
}

export interface QuickAction {
  icon?: ReactNode;
  label: string;
  action: QuickActionImpl;
}

export type QuickActionImpl =
  | { type: "send"; text: string }
  | { type: "navigate"; path: string };

export interface AiPluginRenderProps {
  form: PanelForm;
  contextKey: string;
  sessionId: string | null;
  messages: import("@/libs/agentStream").AgentChatMessage[];
  steps: import("@/libs/agentStream").AgentStepItem[];
  streamingText: string;
  sending: boolean;
  ragHits: import("@/libs/agentStream").RagHitMeta[];
  /** question 多线程：当前等级视图是否被前端"隐藏"（仅隐藏，后端数据保留） */
  viewHidden?: boolean;
  /** question 多线程：当前激活的提示等级（0-3） */
  activeLevel?: number;
  /** 发送消息；可选 hintLevel 仅 SOLVE 场景有效 */
  send: (content: string, hintLevel?: number) => Promise<void>;
  stop: () => void;
  newSession: () => Promise<void>;
  setForm: (form: PanelForm) => void;
  closeShell: () => void;
  deleteSession: (sessionId: string) => Promise<void>;
  loadHistory: () => Promise<import("@/libs/agentStream").AgentChatMessage[]>;
}

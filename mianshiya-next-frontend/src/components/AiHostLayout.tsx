"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useDispatch, useSelector } from "react-redux";
import { Button, Modal } from "antd";
import { RootState } from "@/stores";
import { setPanelForm, PanelForm, openPanel as openPanelAction, setQuestionLevel, clearQuestionLevel, clearAllQuestionLevels } from "@/stores/aiHost";
import { useAiHost } from "@/ai-host/useAiHost";
import FloatingOrb from "@/ai-host/FloatingOrb";
import PanelShell from "@/ai-host/PanelShell";
import { pluginRegistry } from "@/ai-plugins/registry";
import { useSessionStreaming } from "@/ai-session/useSessionStreaming";
import { ContextSnapshot } from "@/ai-session/SessionManager";
import { AiPluginRenderProps } from "@/ai-plugins/types";

/**
 * AiHostLayout —— 宿主总入口，挂载到 app/layout.tsx
 * 
 * 串联链路：
 *   useAiHost → 拿到当前路由解析 + feature flag + panel 状态
 *   pluginRegistry.match → 拿到当前激活插件
 *   插件.onRouteChange → ContextSnapshot
 *   useSessionStreaming → messages / send / stop 等能力
 *   FloatingOrb + PanelShell 渲染
 * 
 * 职责边界：
 *   只做"组装和调度"，不做任何业务逻辑（systemPrompt 由插件决定）
 *   feature flag 关闭时 return null，完全旁路
 */
export default function AiHostLayout() {
  const { route, isHostActive, panelOpen, panelForm, closeAiPanel } = useAiHost();

  // feature flag 关闭 → 完全旁路
  if (!isHostActive) return null;

  return <AiHostInner route={route} panelOpen={panelOpen} panelForm={panelForm} onClose={closeAiPanel} />;
}

// ---- 内层组件：只有宿主激活时才渲染 ----

function AiHostInner(props: {
  route: ReturnType<typeof useAiHost>["route"];
  panelOpen: boolean;
  panelForm: PanelForm;
  onClose: () => void;
}) {
  const { route, panelOpen, panelForm, onClose } = props;
  const dispatch = useDispatch();
  const questionActiveLevel = useSelector((s: RootState) => s.aiHost.questionActiveLevel);
  const questionClearedLevels = useSelector((s: RootState) => s.aiHost.questionClearedLevels);

  // ---- 匹配插件：先按 route.scene 精确命中，再 fallback 到 pathname 正则遍历 ----
  // 这样 parseRouteContext 算出来的 scene 有最终决定权，避免双轨制错位。
  const plugin = useMemo(() => {
    // 1. scene 精确命中（parseRouteContext 的 scene → 插件）
    const byScene = pluginRegistry.getByScene(route.scene);
    if (byScene && byScene.matches(route.pathname)) return byScene;
    // 2. pathname 正则遍历兜底
    const byPath = pluginRegistry.match(route.pathname);
    if (byPath) return byPath;
    // 3. 最后 fallback
    return pluginRegistry.getByScene("home");
  }, [route.scene, route.pathname]);

  // ---- 给 body 注入 data-ai-scene 标记，供 CSS 隐藏旧版面板 ----
  useEffect(() => {
    if (plugin) {
      document.body.dataset.aiScene = plugin.scene;
    } else {
      delete document.body.dataset.aiScene;
    }
    return () => {
      delete document.body.dataset.aiScene;
    };
  }, [plugin]);

  // question 场景：打开 AI 面板 / 进入新题目时回到 L0，避免沿用上次高等级导致额外 token 消耗
  const prevPanelOpenRef = useRef(panelOpen);
  const prevQuestionIdRef = useRef(route.questionId);
  useEffect(() => {
    if (plugin?.scene === "question") {
      const justOpened = panelOpen && !prevPanelOpenRef.current;
      const questionChanged = route.questionId !== prevQuestionIdRef.current;
      if (justOpened || questionChanged) {
        dispatch(setQuestionLevel(0));
      }
    }
    prevPanelOpenRef.current = panelOpen;
    prevQuestionIdRef.current = route.questionId;
  }, [panelOpen, route.questionId, plugin?.scene, dispatch]);

  // ---- contextSnapshot（插件 onRouteChange 返回；null 表示当前路由上下文无效）----
  // 注意：必须放在 if (!plugin) return null 之前——Hooks 不能出现在条件提前返回之后（rules-of-hooks）
  const snapshot = useMemo<ContextSnapshot | null>(() => {
    if (!plugin) return null;
    let snap: ContextSnapshot | null;
    if (!plugin.onRouteChange) {
      snap = {
        scene: plugin.scene,
        contextKey: plugin.scene, // 最简 contextKey
        createdAt: Date.now(),
      };
    } else {
      snap = plugin.onRouteChange(route);
    }
    // question 多线程：激活等级注入 snapshot → contextKey 带 L{n} → 每个等级独立后端 session
    if (snap && plugin.scene === "question") {
      snap = { ...snap, hintLevel: questionActiveLevel };
    }
    return snap;
  }, [plugin, route, questionActiveLevel]);

  if (!plugin) return null;

  if (!snapshot) {
    // 上下文无效 → 不渲染面板，但悬浮球仍然可以显示（让用户手动切换）
    return <OrbOnly sending={false} />;
  }

  return (
    <AiHostWithSession
      plugin={plugin}
      snapshot={snapshot}
      panelOpen={panelOpen}
      panelForm={panelForm}
      onClose={onClose}
      questionActiveLevel={questionActiveLevel}
      questionClearedLevels={questionClearedLevels}
    />
  );
}

// ---- Orb-only 降级：上下文无效时只显示悬浮球，不渲染面板 ----

function OrbOnly({ sending }: { sending: boolean }) {
  return <FloatingOrb sending={sending} />;
}

// ---- 有上下文：完整渲染 Orb + PanelShell ----

function AiHostWithSession(props: {
  plugin: NonNullable<ReturnType<typeof pluginRegistry.match>>;
  snapshot: ContextSnapshot;
  panelOpen: boolean;
  panelForm: PanelForm;
  onClose: () => void;
  questionActiveLevel: number;
  questionClearedLevels: number[];
}) {
  const { plugin, snapshot, panelOpen, panelForm, onClose, questionActiveLevel, questionClearedLevels } = props;
  const dispatch = useDispatch();

  // ---- 会话层 ----
  const session = useSessionStreaming(snapshot);

  // ---- question 多线程：前端视图隐藏过滤（铁律：绝不删后端库）----
  const isQuestion = plugin.scene === "question";
  const levelCleared = isQuestion && questionClearedLevels.includes(questionActiveLevel);
  const viewHidden = levelCleared;
  // cleared 时前端显示空，但后端 session 和消息完整保留
  const effectiveMessages = viewHidden ? [] : session.messages;
  const effectiveStreaming = viewHidden ? "" : session.streamingText;
  const placeholder = isQuestion
    ? [
        "L0 只提示：说说你的卡点，我只给方向",
        "L1 给思路：描述你的思路，我来引导",
        "L2 关键步骤：告诉我卡在哪一步",
        "L3 看讲解：说说你想理解哪部分",
      ][questionActiveLevel]
    : undefined;

  // ---- 宿主能力（传给插件 render 和 PanelShell）----
  const send = useCallback(
    async (content: string, hintLevel?: number) => {
      await session.send(content, "drawer", hintLevel);
    },
    [session],
  );

  const stop = useCallback(() => {
    session.stop();
  }, [session]);

  const newSession = useCallback(async () => {
    try {
      await session.newSession();
    } catch (e) {
      console.warn("[ai-session] 新建会话失败", e);
    }
  }, [session]);

  // ---- 清空：question 场景弹 A/B 二次确认（仅前端隐藏，不删库）----
  const handleClear = useCallback(() => {
    if (!isQuestion) {
      void newSession();
      return;
    }
    let m: ReturnType<typeof Modal.confirm> | null = null;
    const doClearCurrent = () => {
      dispatch(clearQuestionLevel(questionActiveLevel));
      m?.destroy();
    };
    const doClearAll = () => {
      dispatch(clearAllQuestionLevels());
      m?.destroy();
    };
    m = Modal.confirm({
      title: "清空对话",
      icon: null,
      content: (
        <div style={{ display: "flex", flexDirection: "column", gap: 8, marginTop: 8 }}>
          <span style={{ color: "#888", fontSize: 13 }}>仅隐藏前端视图，不会删除后台 AI 历史记录：</span>
          <Button block onClick={doClearCurrent}>清空当前栏（L{questionActiveLevel}）</Button>
          <Button block danger onClick={doClearAll}>清空整个对话（全部等级）</Button>
        </div>
      ),
      footer: null,
      zIndex: 3000,
    });
  }, [isQuestion, questionActiveLevel, dispatch, session]);

  const setForm = useCallback(
    (form: PanelForm) => {
      dispatch(setPanelForm(form));
    },
    [dispatch],
  );

  const openPanel = useCallback(
    (form?: PanelForm) => {
      dispatch(openPanelAction(form));
    },
    [dispatch],
  );

  // ---- 组装插件 render props ----
  const pluginRenderProps: AiPluginRenderProps = {
    form: panelForm,
    contextKey: session.contextKey,
    sessionId: session.sessionId,
    messages: effectiveMessages,
    steps: session.steps,
    streamingText: effectiveStreaming,
    sending: session.sending,
    ragHits: session.ragHits,
    viewHidden,
    activeLevel: isQuestion ? questionActiveLevel : undefined,
    send,
    stop,
    newSession,
    setForm,
    closeShell: onClose,
    deleteSession: session.deleteSession,
    loadHistory: session.loadHistory,
  };

  // ---- PanelShell 渲染（drawer/fullscreen 只有 panelOpen=true 时显示）----
  const showPanel = panelOpen || panelForm === "embedded";

  // 如果插件有 preferredForm，宿主可以覆盖默认形态
  const effectiveForm = plugin.preferredForm ?? panelForm;

  // 按 scene 回退的默认气泡文案
  const defaultBubbleByScene: Record<string, string> = {
    home: "hi，看看这个平台能帮你什么 👋",
    questions: "不知道练什么方向？我帮你挑题库 🎯",
    question: "同学，这道题卡在哪一步？我陪你拆开看 🔍",
    interview: "来一轮模拟面试？我当你的 AI 面试官 🎤",
    generic: "同学，有需要喊我喔～",
  };
  const bubbleText = plugin.bubbleText ?? defaultBubbleByScene[plugin.scene] ?? defaultBubbleByScene.generic;

  return (
    <>
      {/* 悬浮球：始终渲染 */}
      <FloatingOrb sending={session.sending} bubbleText={bubbleText} />

      {/* 面板壳：openPanel 触发 drawer/fullscreen；embedded 始终渲染 */}
      {showPanel && (
        <PanelShell
          title={plugin.title}
          scene={plugin.scene}
          form={effectiveForm}
          mood={session.sending ? "thinking" : "idle"}
          sending={session.sending}
          messages={effectiveMessages}
          streamingText={effectiveStreaming}
          onSend={send}
          onStop={stop}
          onNewSession={newSession}
          onClearCurrent={handleClear}
          suppressClearPopconfirm={isQuestion}
          placeholder={placeholder}
          onClose={effectiveForm !== "embedded" ? onClose : undefined}
          contentHeader={plugin.renderContentHeader?.(pluginRenderProps)}
        >
          {plugin.render(pluginRenderProps)}
        </PanelShell>
      )}
    </>
  );
}

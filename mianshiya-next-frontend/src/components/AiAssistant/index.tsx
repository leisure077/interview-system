"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { usePathname } from "next/navigation";
import { Button, Drawer, message, Popconfirm, Space, Tag, Typography } from "antd";
import {
  BookOutlined,
  BulbOutlined,
  ClearOutlined,
  RedoOutlined,
  ReloadOutlined,
  SmileOutlined,
  StopOutlined,
} from "@ant-design/icons";
import MoShi, { MoShiMood } from "./MoShi";
import Composer from "@/components/AiSolve/Composer";
import MdViewer from "@/components/MdViewer";
import { useSelector } from "react-redux";
import { RootState } from "@/stores";
import {
  AgentChatMessage,
  RagHitMeta,
  createSolveSession,
  deleteAgentSession,
  finishAgentSession,
  getAgentQuota,
  getAgentSession,
  listAgentSessions,
  sendAgentMessage,
  stopAgentSession,
} from "@/libs/agentStream";
import "./assistant.css";

/** 靠边停靠的小水獭尺寸 */
const DOCK_SIZE = 118;
/** 无操作多久后进入休眠（毫秒） */
const SLEEP_AFTER = 30000;
/** 点击后的弹跳时长，播完再打开面板，保证动画能被看到 */
const BOUNCE_MS = 420;
/** 被戳时的随机回应 */
const POKE_LINES = [
  "来啦来啦～",
  "墨师在，随时开讲！",
  "戳我一下，思路就来～",
  "这道题交给我！",
  "别戳啦，快告诉我哪儿不会～",
];

/**
 * 美化助手正文：mock / 工具降级场景下，原始回答里会混有
 * 「ERROR: 工具执行异常 …（堆栈）」这类内部噪音，糊在正文里很难看。
 * 统一折叠成一行友好的降级提示（markdown 引用块，渲染成蓝色提示条）。
 */
const sanitizeAssistantContent = (raw: string): string => {
  if (!raw) return "";
  const lines = raw.split("\n");
  const hasError = lines.some((line) => /ERROR:|工具执行异常[:：]/.test(line));
  if (!hasError) return raw;
  return (
    lines
      .filter((line) => !/^\s*(?:[-*]\s*)?(?:参考片段[:：])?\s*ERROR:/.test(line) && !/工具执行异常[:：]/.test(line))
      .join("\n")
      .concat("\n\n> ⚠️ 知识检索暂不可用（演示环境未启动 ES），墨师已基于题面继续引导")
  );
};

const QUICK_PROMPTS = [
  { icon: <BulbOutlined />, label: "给点提示", text: "请给我一点提示，先不要告诉我答案" },
  { icon: <BookOutlined />, label: "讲解此题", text: "请帮我拆解这道题的完整思路" },
  { icon: <RedoOutlined />, label: "换个思路", text: "我卡在另一个方向了，换个思路引导我" },
];

/**
 * 「墨师」全局 AI 导学助手：悬浮球 + 侧滑面板。
 *
 * - 小水獭挂全局布局，登录后常驻在右下角；点击弹跳后展开面板
 * - 面板复用后端 SOLVE 会话能力：题目页唤起自动绑定 questionId，其余页面为通用提问
 * - 形象状态机由 SSE 事件驱动：step→thinking、delta→speaking、done→idle、finish(答对)→celebrate
 * - 快捷指令条把「用户不知道怎么问」变成一键预设 prompt
 */
const AiAssistant = () => {
  const loginUser = useSelector((state: RootState) => state.loginUser);
  const pathname = usePathname();

  const [open, setOpen] = useState(false);
  const [bubbleDismissed, setBubbleDismissed] = useState(false);
  const [sleeping, setSleeping] = useState(false);
  const [bouncing, setBouncing] = useState(false);
  const [pokeLine, setPokeLine] = useState<string | null>(null);
  const [mood, setMood] = useState<MoShiMood>("idle");
  const [sessionId, setSessionId] = useState<string>();
  const [messages, setMessages] = useState<AgentChatMessage[]>([]);
  const [streamingText, setStreamingText] = useState("");
  const [sending, setSending] = useState(false);
  const [remainingTurns, setRemainingTurns] = useState<number>();
  const [review, setReview] = useState<string>();
  /** 本轮回答参考的题库片段（预检索命中 → 引用来源卡片） */
  const [ragHits, setRagHits] = useState<RagHitMeta[]>([]);
  const abortRef = useRef<AbortController>();
  const streamRef = useRef("");
  const bounceTimerRef = useRef<number>();
  const listBottomRef = useRef<HTMLDivElement>(null);

  /** 从当前路由解析题目上下文：/question/[id] 与 /bank/[bankId]/question/[id] */
  const questionId = (() => {
    const m1 = pathname?.match(/^\/question\/(\d+)/);
    if (m1) return Number(m1[1]);
    const m2 = pathname?.match(/^\/bank\/\d+\/question\/(\d+)/);
    if (m2) return Number(m2[1]);
    return undefined;
  })();
  /** 只有真题（题目详情）页才展开解题辅助；其余页面只保留「开始做题」气泡 */
  const isQuestionPage = questionId !== undefined;

  const refreshQuota = useCallback(() => {
    if (!loginUser.id) return;
    getAgentQuota()
      .then((q) => setRemainingTurns(q.remainingTurns))
      .catch(() => {});
  }, [loginUser.id]);

  useEffect(() => {
    if (open) {
      refreshQuota();
    }
  }, [open, refreshQuota]);

  /** 长时间无操作：让墨师靠边打盹；一旦有输出 / 打开面板立即唤醒 */
  useEffect(() => {
    if (open || sending || mood !== "idle") {
      setSleeping(false);
      return;
    }
    if (sleeping) return;
    const timer = window.setTimeout(() => setSleeping(true), SLEEP_AFTER);
    return () => window.clearTimeout(timer);
  }, [open, sending, mood, sessionId, sleeping]);

  /** 卸载时清掉未播完的弹跳定时器 */
  useEffect(() => {
    return () => {
      if (bounceTimerRef.current) window.clearTimeout(bounceTimerRef.current);
    };
  }, []);

  /** 消息列表自动滚到底 */
  useEffect(() => {
    listBottomRef.current?.scrollIntoView({ behavior: "smooth", block: "end" });
  }, [messages, streamingText]);

  /** 打开面板：有会话则恢复（断线回放语义），无会话待首条消息时创建 */
  const openPanel = () => {
    setSleeping(false);
    setOpen(true);
    if (sessionId) {
      getAgentSession(sessionId)
        .then((s) => {
          setMessages(s.messages ?? []);
        })
        .catch(() => {
          /* 会话可能已删除，忽略 */
        });
    }
  };

  /** 点击小水獭：先弹跳 + 随机回应，动画播完再打开面板 */
  const handleMascotActivate = () => {
    if (open || bouncing) return;
    setSleeping(false);
    setBubbleDismissed(false);
    setPokeLine(POKE_LINES[Math.floor(Math.random() * POKE_LINES.length)]);
    setBouncing(true);
    if (bounceTimerRef.current) window.clearTimeout(bounceTimerRef.current);
    // 系统关闭动效时不再等待弹跳
    const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    bounceTimerRef.current = window.setTimeout(() => {
      setBouncing(false);
      setPokeLine(null);
      openPanel();
    }, reduceMotion ? 0 : BOUNCE_MS);
  };

  /** 确保会话存在：首条消息时创建，题目页自动绑定 questionId（见 doSend 内联实现） */

  const doSend = async (content: string) => {
    if (sending || !sessionId && !content.trim()) return;
    setSleeping(false);
    setSending(true);
    setStreamingText("");
    setRagHits([]);
    streamRef.current = "";
    setMood("thinking");
    setMessages((prev) => [...prev, { role: "USER", content, status: "DONE" }]);
    // 注意：不能在 finally 里直接读 state sessionId —— 首条消息时 ensureSession
    // 刚 setSessionId，闭包里的值仍是 undefined，会导致首轮结束不回查会话、
    // 助手回答永远不进 messages（表现为「第二次提问才看到第一次回答」）。
    // 必须用局部变量承接新建/既有的会话 id。
    let sid = sessionId;
    try {
      if (!sid) {
        const created = await createSolveSession(questionId ?? 0, 0, undefined);
        setSessionId(created.id);
        sid = created.id;
      }
      const clientMsgId = `web-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
      abortRef.current = new AbortController();
      await sendAgentMessage(
        sid,
        { clientMsgId, content },
        {
          onStep: () => setMood("thinking"),
          onRagHits: (hits) => setRagHits(hits),
          onDelta: (text) => {
            setMood("speaking");
            streamRef.current += text;
            setStreamingText(streamRef.current);
          },
          onDone: (meta) => {
            setMood("idle");
            if (meta.ragHits?.length) {
              setRagHits(meta.ragHits);
            }
          },
          onFailed: (msg) => {
            setMood("idle");
            message.error(msg);
          },
          onConnectionError: () => {
            setMood("idle");
            message.error("连接中断，请稍后重试");
          },
        },
        abortRef.current.signal,
      );
    } catch (e) {
      setMood("idle");
      message.error((e as Error).message || "发送失败");
    } finally {
      setSending(false);
      setStreamingText("");
      // 回查会话拿最终消息（流式期间前端只有本地拼接文本）
      if (sid) {
        getAgentSession(sid)
          .then((s) => setMessages(s.messages ?? []))
          .catch(() => {});
      }
      refreshQuota();
    }
  };

  /** 结束陪练：答对了 → 墨师庆祝 + 结算报告 */
  const finishPractice = async (solved: boolean) => {
    if (!sessionId) {
      message.info("还没有开始对话");
      return;
    }
    try {
      const res = await finishAgentSession(sessionId, solved, Date.now());
      setReview(res.review);
      if (solved) {
        setMood("celebrate");
        setTimeout(() => setMood("idle"), 2400);
      }
      refreshQuota();
    } catch (e) {
      message.error((e as Error).message || "结算失败");
    }
  };

  /** 停止生成 */
  const stop = async () => {
    abortRef.current?.abort();
    if (sessionId) {
      stopAgentSession(sessionId).catch(() => {});
    }
    setSending(false);
    setMood("idle");
  };

  /** 新会话 */
  const newSession = () => {
    abortRef.current?.abort();
    setSessionId(undefined);
    setMessages([]);
    setStreamingText("");
    setReview(undefined);
    setRagHits([]);
    setMood("idle");
  };

  /** 清除全部历史会话：分页拉取本账号 SOLVE 会话并逐个删除，最后重置当前面板 */
  const clearHistory = async () => {
    abortRef.current?.abort();
    let deleted = 0;
    try {
      // 每次都拉第一页并整页删除，直到拉空；后端 pageSize 上限 50
      for (let round = 0; round < 100; round++) {
        const page = await listAgentSessions(1, 50);
        const records = page.records ?? [];
        if (records.length === 0) break;
        await Promise.all(records.map((s) => deleteAgentSession(s.id).catch(() => null)));
        deleted += records.length;
      }
      setSessionId(undefined);
      setMessages([]);
      setStreamingText("");
      setReview(undefined);
      setRagHits([]);
      setMood("idle");
      refreshQuota();
      message.success(deleted > 0 ? `已清除 ${deleted} 个历史会话` : "没有需要清除的历史");
    } catch (e) {
      message.error((e as Error).message || "清除失败，请稍后重试");
    }
  };

  if (!loginUser.id) {
    return null;
  }

  // 题目大全页已内置「墨师 · 题库推荐」面板，不再叠加悬浮形象
  if ((pathname ?? "").replace(/\/$/, "") === "/questions") {
    return null;
  }

  /** 面板关闭时长时间无操作 → 打盹；打开后永远醒着 */
  const displayMood: MoShiMood = !open && sleeping ? "sleeping" : mood;

  const bubbleText: Record<MoShiMood, string> = {
    idle: isQuestionPage ? "同学，这道题卡在哪一步？我陪你拆开看。" : "有问题随时喊我，墨师在线陪练。",
    thinking: "嗯……让我先把关键词圈出来。",
    speaking: "来，先看这题的考点，我们一步步拆。",
    sleeping: "（墨师打了个小盹儿……）",
    celebrate: "漂亮！思路完全正确，继续保持～",
  };
  const bubbleMessage = pokeLine ?? bubbleText[displayMood];

  return (
    <>
      {/* 靠边停靠的小水獭 + 气泡提示 */}
      {!open && (
        <div className="moshi-dock" onMouseEnter={() => setSleeping(false)}>
          {!bubbleDismissed && (
            <div
              className="moshi-dock-bubble"
              role="button"
              tabIndex={0}
              onClick={handleMascotActivate}
              onKeyDown={(e) => {
                if (e.key === "Enter" || e.key === " ") {
                  e.preventDefault();
                  handleMascotActivate();
                }
              }}
            >
              <span className="moshi-dock-name">墨师</span>
              <span className="moshi-dock-msg">{bubbleMessage}</span>
              <button
                type="button"
                className="moshi-dock-close"
                aria-label="关闭提示"
                onClick={(e) => {
                  e.stopPropagation();
                  setBubbleDismissed(true);
                }}
              >
                ×
              </button>
            </div>
          )}
          <button
            type="button"
            className={`moshi-dock-mascot${sending ? " is-busy" : ""}${bouncing ? " is-bouncing" : ""}`}
            onClick={handleMascotActivate}
            title="墨师 · AI 陪练"
            aria-label="墨师 · AI 陪练"
          >
            {bouncing && <span className="moshi-dock-ripple" aria-hidden />}
            <MoShi mood={displayMood} size={DOCK_SIZE} />
          </button>
        </div>
      )}

      {/* 侧滑面板 */}
      <Drawer
        open={open}
        onClose={() => setOpen(false)}
        placement="right"
        width={380}
        title={
          <Space>
            <MoShi mood={mood} size={32} />
            <span>墨师 · AI 陪练</span>
          </Space>
        }
        styles={{ body: { padding: 12, display: "flex", flexDirection: "column", height: "100%" } }}
      >
        {/* 上下文卡 */}
        {questionId ? (
          <div className="assistant-context-card">
            <BookOutlined />
            <span>当前题目 #{questionId}，墨师会围绕这道题引导你</span>
          </div>
        ) : (
          <div className="assistant-context-card assistant-context-plain">
            <BookOutlined />
            <span>通用模式：去题目详情页唤起可自动绑定题目</span>
          </div>
        )}

        {/* 快捷指令条 */}
        <div className="assistant-quick-actions">
          {QUICK_PROMPTS.map((p) => (
            <Button key={p.label} size="small" icon={p.icon} disabled={sending} onClick={() => doSend(p.text)}>
              {p.label}
            </Button>
          ))}
          <Button
            size="small"
            icon={<SmileOutlined />}
            disabled={!sessionId || sending}
            onClick={() => finishPractice(true)}
          >
            我做出来了
          </Button>
        </div>

        {/* 消息流 */}
        <div className="assistant-messages">
          {messages.length === 0 && !streamingText && !sending ? (
            <div className="assistant-welcome">
              <MoShi mood="idle" size={80} />
              <div className="assistant-welcome-title">你好，我是墨师</div>
              <div className="assistant-welcome-sub">
                你的 AI 陪练导师。我不会直接给答案，
                <br />
                而是一步步引导你自己想明白。
              </div>
              <div className="assistant-welcome-tips">
                {QUICK_PROMPTS.map((p) => (
                  <div key={p.label} className="assistant-welcome-tip" onClick={() => doSend(p.text)}>
                    {p.icon}
                    <span>{p.text}</span>
                  </div>
                ))}
              </div>
            </div>
          ) : (
            messages.map((m, i) =>
              m.role === "USER" ? (
                <div key={i} className="assistant-msg assistant-msg-user">
                  <div className="assistant-bubble assistant-bubble-user">{m.content}</div>
                </div>
              ) : m.role === "ASSISTANT" && m.content?.trim() ? (
                // 后端会把「带 toolCalls 的中间态 assistant 消息」（content 为空）也落库，
                // 用于模型续轮上下文；这些不渲染，否则会出现空气泡。
                <div key={i} className="assistant-msg">
                  <MoShi mood="idle" size={28} />
                  <div className="assistant-bubble">
                    <MdViewer value={sanitizeAssistantContent(m.content)} />
                  </div>
                </div>
              ) : null,
            )
          )}
          {(streamingText || sending) && (
            <div className="assistant-msg">
              <MoShi mood={mood} size={28} />
              <div className="assistant-bubble">
                {streamingText ? (
                  <MdViewer value={sanitizeAssistantContent(streamingText)} />
                ) : (
                  <span className="assistant-typing">墨师思考中</span>
                )}
              </div>
            </div>
          )}
          {ragHits.length > 0 && !sending && (
            // 预检索引用来源：对应最近一条助手回答，新提问即重置
            <div className="assistant-rag-sources">
              <div className="assistant-rag-sources-title">
                <BookOutlined />
                <span>参考来源 · {ragHits.length} 条题库片段</span>
              </div>
              <ul>
                {ragHits.map((h, i) => (
                  <li key={i}>
                    {h.currentQuestion && <Tag color="success" className="assistant-rag-tag">本题</Tag>}
                    <span className="assistant-rag-item-title">{h.title ?? `题目 ${h.questionId}`}</span>
                    <span className="assistant-rag-item-type">{h.chunkType}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
          {review && (
            <div className="assistant-review">
              <Tag color="success">本局结算</Tag>
              <Typography.Text type="secondary">{review}</Typography.Text>
            </div>
          )}
          <div ref={listBottomRef} />
        </div>

        {/* 输入区 */}
        <div className="assistant-footer">
          <Composer sending={sending} onSend={doSend} onStop={stop} />
          <div className="assistant-meta">
            <span>剩余 {remainingTurns ?? "-"} 轮</span>
            <Popconfirm
              title="清除全部历史？"
              description="将删除你所有的陪练会话记录，不可恢复。"
              okText="清除"
              cancelText="取消"
              okButtonProps={{ danger: true }}
              onConfirm={clearHistory}
            >
              <Button type="text" size="small" icon={<ClearOutlined />} danger disabled={sending}>
                清除历史
              </Button>
            </Popconfirm>
            <Button type="text" size="small" icon={<ReloadOutlined />} onClick={newSession}>
              新会话
            </Button>
            {sending && (
              <Button type="text" size="small" icon={<StopOutlined />} danger onClick={stop}>
                停止
              </Button>
            )}
          </div>
        </div>
      </Drawer>
    </>
  );
};

export default AiAssistant;

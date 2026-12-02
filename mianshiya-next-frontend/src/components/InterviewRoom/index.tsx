"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Button, Input, Tag, Tooltip, message } from "antd";
import {
  AudioOutlined,
  PauseCircleOutlined,
  ReloadOutlined,
  SendOutlined,
  SoundOutlined,
  StopOutlined,
} from "@ant-design/icons";
import { AgentSessionDetail, getAgentSession, sendAgentMessage } from "@/libs/agentStream";
import {
  InterviewReport,
  InterviewStartResult,
  InterviewState,
  getInterviewReport,
  getInterviewState,
  streamInterviewOpening,
  streamInterviewReport,
} from "@/libs/interviewApi";
import { SentenceSplitter, TtsSpeaker, VoiceRecognizer, isTtsSupported } from "./voiceShell";
import MoShi from "@/components/AiAssistant/MoShi";
import MdViewer from "@/components/MdViewer";
import { stripPromptFence } from "@/utils/promptText";
import "./interview.css";

interface ChatItem {
  role: "USER" | "ASSISTANT";
  content: string;
  streaming?: boolean;
}

interface InterviewRoomProps {
  plan: InterviewStartResult;
  onExit?: () => void;
}

/**
 * 面试房间：问题进度条 + 问答记录 + 语音壳（三层降级）+ 报告面板。
 * <p>
 * 语音壳是纯前端 I/O 适配层：ASR（Web Speech Recognition）→ 文字（复用 agent SSE）
 * → TTS（Web Speech Synthesis，分句播报）。任一层不可用都自动降级，核心链路不受损。
 */
export default function InterviewRoom({ plan, onExit }: InterviewRoomProps) {
  const [items, setItems] = useState<ChatItem[]>([]);
  const [state, setState] = useState<InterviewState | null>(null);
  const [input, setInput] = useState("");
  const [sending, setSending] = useState(false);
  const [micEnabled, setMicEnabled] = useState(false);
  const [interim, setInterim] = useState("");
  const [speaking, setSpeaking] = useState(false);
  const [report, setReport] = useState<InterviewReport | null>(null);
  const [reportStreaming, setReportStreaming] = useState(false);
  const [degradeNotice, setDegradeNotice] = useState<string[]>([]);

  const splitterRef = useRef(new SentenceSplitter());
  const ttsRef = useRef<TtsSpeaker | null>(null);
  const recognizerRef = useRef<VoiceRecognizer | null>(null);
  const micEnabledRef = useRef(false);
  const sendMessageRef = useRef<(text: string) => void>(() => {});
  const bottomRef = useRef<HTMLDivElement>(null);
  const transcriptRef = useRef<HTMLDivElement>(null);
  /** 同步发送锁：state 的 sending 是异步生效的，拦不住同一帧内的重复触发 */
  const sendingRef = useRef(false);
  /** 是否吸附在底部：用户手动上滚后置 false，滚回底部后恢复自动跟随 */
  const stickRef = useRef(true);
  const abortRef = useRef<AbortController | null>(null);
  /** 开场白只自动触发一次（StrictMode 下 effect 会跑两遍） */
  const openingRef = useRef(false);

  // ---- 语音壳初始化（I/O 适配层，三层降级） ----
  useEffect(() => {
    const notices: string[] = [];
    const tts = new TtsSpeaker();
    tts.onSpeakingChange = setSpeaking;
    ttsRef.current = tts;
    if (!isTtsSupported()) {
      notices.push("当前浏览器不支持语音播报，已降级为纯字幕模式");
    }
    const recognizer = new VoiceRecognizer({
      onInterim: (text) => setInterim(text),
      onFinal: (text) => {
        setInterim("");
        if (!text) {
          return;
        }
        if (micEnabledRef.current) {
          // 语音自动发送（识别即提交）
          sendMessageRef.current(text);
        } else {
          setInput((prev) => (prev ? `${prev} ${text}` : text));
        }
      },
      onError: (msg) => {
        message.warning(msg);
        setMicEnabled(false);
        micEnabledRef.current = false;
      },
    });
    recognizerRef.current = recognizer;
    if (!recognizer.supported) {
      notices.push("当前浏览器不支持语音识别，已降级为文字输入（推荐 Chrome/Edge）");
    }
    setDegradeNotice(notices);
    return () => {
      tts.cancel();
      recognizer.stop();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const refreshState = useCallback(async (sessionId: string) => {
    try {
      const next = await getInterviewState(sessionId);
      setState(next);
    } catch {
      // 进度查询失败不阻塞对话
    }
  }, []);

  // ---- 恢复会话（刷新页面 / 换设备继续面试） ----
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const detail: AgentSessionDetail = await getAgentSession(plan.sessionId);
        if (cancelled) {
          return;
        }
        const restored: ChatItem[] = (detail.messages ?? [])
          .filter((m) => m.role === "USER" || m.role === "ASSISTANT")
          .map((m) => ({ role: m.role as "USER" | "ASSISTANT", content: m.content ?? "" }));
        setItems(restored);
        // 新面试：候选人还没说话，先让面试官开场（结合简历诊断 + 第一题）
        if (restored.length === 0 && !openingRef.current) {
          openingRef.current = true;
          void runOpening();
        }
      } catch {
        // 恢复失败不影响新对话
      }
      await refreshState(plan.sessionId);
      try {
        const existing = await getInterviewReport(plan.sessionId);
        if (!cancelled && existing) {
          setReport(existing);
        }
      } catch {
        // 报告查询失败忽略
      }
    })();
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [plan.sessionId]);

  useEffect(() => {
    // 只在用户本来就停留在底部时才跟随输出；用户上滚查看历史时不抢滚动条
    if (!stickRef.current) {
      return;
    }
    const el = transcriptRef.current;
    if (el) {
      el.scrollTop = el.scrollHeight;
    }
  }, [items, interim]);

  const speakSentences = useCallback((sentences: string[]) => {
    if (!isTtsSupported()) {
      return;
    }
    const recognizer = recognizerRef.current;
    const tts = ttsRef.current;
    if (!tts || sentences.length === 0) {
      return;
    }
    // 播报期间暂停拾音，避免 TTS 回声被识别成候选人发言
    recognizer?.stop();
    sentences.forEach((s) => tts.enqueue(s));
  }, []);

  /**
   * 开场白：进入房间且会话还没有任何消息时自动触发。
   * 一次输出「结合简历的诊断 + 第一题」并落库为第一条助手消息——候选人不用先说话。
   */
  const runOpening = useCallback(async () => {
    sendingRef.current = true;
    setSending(true);
    stickRef.current = true;
    splitterRef.current.reset();
    setItems([{ role: "ASSISTANT", content: "", streaming: true }]);
    const controller = new AbortController();
    abortRef.current = controller;
    try {
      await streamInterviewOpening(
        plan.sessionId,
        {
          // 与正常回复同一套纯函数更新，StrictMode 双调用也不会重复拼接
          onDelta: (delta) => {
            setItems((prev) => {
              const index = prev.length - 1;
              if (index < 0 || prev[index].role !== "ASSISTANT") {
                return prev;
              }
              return [
                ...prev.slice(0, index),
                { ...prev[index], content: prev[index].content + delta },
              ];
            });
            speakSentences(splitterRef.current.feed(delta));
          },
          onDone: () => {
            setItems((prev) => {
              const index = prev.length - 1;
              if (index < 0 || prev[index].role !== "ASSISTANT" || !prev[index].streaming) {
                return prev;
              }
              return [...prev.slice(0, index), { ...prev[index], streaming: false }];
            });
            const rest = splitterRef.current.flush();
            if (rest) {
              speakSentences([rest]);
            }
            refreshState(plan.sessionId);
            if (micEnabledRef.current) {
              recognizerRef.current?.start();
            }
          },
          onFailed: (msg) => {
            message.error(msg);
            setItems((prev) => {
              const index = prev.length - 1;
              if (index < 0) {
                return prev;
              }
              const last = prev[index];
              return last.role === "ASSISTANT" && !last.content ? prev.slice(0, index) : prev;
            });
          },
          onConnectionError: () => {
            message.error("开场白加载失败，请刷新页面重试");
          },
        },
        controller.signal,
      );
    } finally {
      sendingRef.current = false;
      setSending(false);
      setItems((prev) => {
        const index = prev.length - 1;
        if (index < 0 || prev[index].role !== "ASSISTANT" || !prev[index].streaming) {
          return prev;
        }
        return [...prev.slice(0, index), { ...prev[index], streaming: false }];
      });
    }
  }, [plan.sessionId, refreshState, speakSentences]);

  const sendMessage = useCallback(
    async (content: string) => {
      const text = content.trim();
      // 语音识别 onFinal 与回车/点击可能在同一帧内重复触发；sending 是异步 state，
      // 只用它判重会漏掉，最终两路 SSE 同时写进同一条消息，形成词级交错重复
      if (!text || sendingRef.current) {
        return;
      }
      sendingRef.current = true;
      setSending(true);
      setInput("");
      // 主动发言时回到跟随底部
      stickRef.current = true;
      ttsRef.current?.cancel();
      splitterRef.current.reset();
      setItems((prev) => [
        ...prev,
        { role: "USER", content: text },
        { role: "ASSISTANT", content: "", streaming: true },
      ]);
      const controller = new AbortController();
      abortRef.current = controller;
      try {
        await sendAgentMessage(
          plan.sessionId,
          { clientMsgId: crypto.randomUUID(), content: text },
          {
            // 更新函数必须是纯函数：StrictMode 会故意调用两次校验纯度，
            // 一旦就地改 prev 里的对象（last.content += delta），同一个 delta 就被拼两遍
            onDelta: (delta) => {
              setItems((prev) => {
                const index = prev.length - 1;
                if (index < 0 || prev[index].role !== "ASSISTANT") {
                  return prev;
                }
                return [
                  ...prev.slice(0, index),
                  { ...prev[index], content: prev[index].content + delta },
                ];
              });
              // 分句喂 TTS：只吃原始增量，与上屏累加器互不影响
              speakSentences(splitterRef.current.feed(delta));
            },
            onDone: () => {
              setItems((prev) => {
                const index = prev.length - 1;
                if (index < 0 || prev[index].role !== "ASSISTANT" || !prev[index].streaming) {
                  return prev;
                }
                return [...prev.slice(0, index), { ...prev[index], streaming: false }];
              });
              const rest = splitterRef.current.flush();
              if (rest) {
                speakSentences([rest]);
              }
              refreshState(plan.sessionId);
              // 播报结束后恢复拾音
              if (micEnabledRef.current) {
                recognizerRef.current?.start();
              }
            },
            onFailed: (msg) => {
              message.error(msg);
              // 失败且一个字都没吐时撤掉空气泡
              setItems((prev) => {
                const index = prev.length - 1;
                if (index < 0) {
                  return prev;
                }
                const last = prev[index];
                return last.role === "ASSISTANT" && !last.content ? prev.slice(0, index) : prev;
              });
            },
            onQuotaWarning: (msg) => message.warning(msg),
            onConnectionError: () => {
              message.error("网络异常，请稍后重试");
            },
          },
          controller.signal,
        );
      } finally {
        // 正常完成由 onDone 收尾；用户点「停止」时不发 done，这里统一兜底，
        // 否则输入框会一直禁用、光标一直闪
        sendingRef.current = false;
        setSending(false);
        setItems((prev) => {
          const index = prev.length - 1;
          if (index < 0 || prev[index].role !== "ASSISTANT" || !prev[index].streaming) {
            return prev;
          }
          return [...prev.slice(0, index), { ...prev[index], streaming: false }];
        });
      }
    },
    [plan.sessionId, speakSentences, refreshState],
  );

  // 语音回调拿最新版 sendMessage（避免闭包捕获首帧的旧 sending 状态）
  sendMessageRef.current = sendMessage;

  const toggleMic = useCallback(() => {
    const recognizer = recognizerRef.current;
    if (!recognizer?.supported) {
      message.warning("当前浏览器不支持语音识别，请使用文字输入");
      return;
    }
    if (micEnabledRef.current) {
      micEnabledRef.current = false;
      setMicEnabled(false);
      recognizer.stop();
      setInterim("");
    } else {
      ttsRef.current?.cancel();
      micEnabledRef.current = true;
      setMicEnabled(true);
      recognizer.start();
    }
  }, []);

  const interruptSpeaking = useCallback(() => {
    ttsRef.current?.cancel();
    if (micEnabledRef.current) {
      recognizerRef.current?.start();
    }
  }, []);

  const generateReport = useCallback(async () => {
    if (reportStreaming) {
      return;
    }
    setReportStreaming(true);
    setReport(null);
    ttsRef.current?.cancel();
    const controller = new AbortController();
    const contentRef = { current: "" };
    await streamInterviewReport(
      plan.sessionId,
      {
        onDelta: (delta) => {
          contentRef.current += delta;
          setReport({
            id: 0,
            sessionId: plan.sessionId,
            reportContent: contentRef.current,
          });
        },
        onDone: (meta) => {
          setReport((prev) => ({
            ...(prev ?? { id: 0, sessionId: plan.sessionId, reportContent: contentRef.current }),
            ...meta,
            reportContent: contentRef.current,
          }));
          setReportStreaming(false);
          message.success(meta.replayed ? "已回放缓存报告" : "面试报告生成完成");
        },
        onFailed: (msg) => {
          message.error(msg);
          setReportStreaming(false);
          setReport(null);
        },
        onConnectionError: () => {
          message.error("网络异常，报告生成中断");
          setReportStreaming(false);
        },
      },
      controller.signal,
    );
  }, [plan.sessionId, reportStreaming]);

  const questionCount = state?.questionCount ?? plan.questionIds.length;
  const currentTitle = state?.currentQuestionTitle ?? plan.questionTitles[0];
  const answered = state?.answeredCount ?? 0;
  const phaseText = state
    ? state.phase === "OPENING"
      ? "等待首答"
      : state.phase === "FINISHED"
        ? "问答结束"
        : state.roundInQuestion === 0
          ? "主回答轮"
          : "追问轮"
    : "加载中";

  return (
    <div className="interview-room">
      <div className="interview-header">
        <div className="interview-header-left">
          <span className="interview-avatar" aria-hidden>
            <MoShi mood="idle" size={40} />
          </span>
          <div>
            <div className="interview-position">AI 模拟面试 · {plan.position}</div>
            <div className="interview-sub">
              <Tag color="green">{phaseText}</Tag>
              <Tag color="blue">
                第 {Math.floor(answered / 2) + 1}/{questionCount} 题
              </Tag>
              {plan.resumeFileName ? (
                <Tooltip title={plan.resumeFileName}>
                  <Tag color="purple">已结合简历</Tag>
                </Tooltip>
              ) : null}
              {speaking ? <Tag color="orange">正在播报</Tag> : null}
              {micEnabled ? <Tag color="processing">聆听中…</Tag> : null}
            </div>
          </div>
        </div>
        <div className="interview-header-right">
          <Tooltip title="打断当前播报">
            <Button
              icon={<PauseCircleOutlined />}
              disabled={!speaking}
              onClick={interruptSpeaking}
              size="small"
            >
              打断
            </Button>
          </Tooltip>
          {onExit ? (
            <Button size="small" onClick={onExit}>
              退出面试
            </Button>
          ) : null}
        </div>
      </div>

      <div className="interview-progress">
        {plan.questionTitles.map((title, index) => (
          <div
            key={index}
            className={`interview-progress-step ${
              index < (state?.questionIndex ?? 0) ? "done" : index === (state?.questionIndex ?? 0) ? "active" : ""
            }`}
          >
            <span className="step-index">{index + 1}</span>
            <span className="step-title" title={title}>
              {title}
            </span>
          </div>
        ))}
      </div>

      <div
        className="interview-transcript"
        ref={transcriptRef}
        onScroll={() => {
          const el = transcriptRef.current;
          if (!el) {
            return;
          }
          stickRef.current = el.scrollHeight - el.scrollTop - el.clientHeight < 64;
        }}
      >
        <div className="interview-question-card">
          <div className="question-label">当前题目</div>
          <div className="question-title">{currentTitle ?? "—"}</div>
        </div>
        {items.map((item, index) => (
          <div key={index} className={`interview-msg ${item.role === "USER" ? "self" : "interviewer"}`}>
            <div className="msg-role">{item.role === "USER" ? "我" : "面试官"}</div>
            {item.role === "USER" ? (
              <div className="msg-content">{item.content}</div>
            ) : (
              <div className="msg-content interview-md">
                {item.streaming ? (
                  // 流式期间只上纯文本：增量常常停在 `**`、列表符号等半截结构上，
                  // 交给 Markdown 解析会把题干渲染断（如「题目：React"」换行错位）
                  <div className="msg-streaming-text">
                    {item.content || "…"}
                    <span className="msg-caret">▍</span>
                  </div>
                ) : (
                  <MdViewer value={stripPromptFence(item.content)} />
                )}
              </div>
            )}
          </div>
        ))}
        {interim ? (
          <div className="interview-msg self">
            <div className="msg-role">我（识别中）</div>
            <div className="msg-content interim">{interim}</div>
          </div>
        ) : null}
        <div ref={bottomRef} />
      </div>

      {degradeNotice.length > 0 ? (
        <div className="interview-degrade">
          {degradeNotice.map((notice) => (
            <div key={notice}>⚠ {notice}</div>
          ))}
        </div>
      ) : null}

      <div className="interview-input-bar">
        <Tooltip title={micEnabled ? "关闭麦克风" : "开启语音回答"}>
          <Button
            type={micEnabled ? "primary" : "default"}
            shape="circle"
            icon={<AudioOutlined />}
            onClick={toggleMic}
            disabled={sending}
            className={micEnabled ? "mic-on" : ""}
          />
        </Tooltip>
        <Input.TextArea
          autoSize={{ minRows: 1, maxRows: 4 }}
          placeholder={micEnabled ? "正在聆听，可直接说话；也可以打字补充" : "输入你的回答（或开启左侧麦克风语音作答）"}
          value={input}
          disabled={sending}
          onChange={(e) => setInput(e.target.value)}
          onPressEnter={(e) => {
            if (!e.shiftKey) {
              e.preventDefault();
              if (input.trim()) {
                sendMessage(input);
              }
            }
          }}
        />
        <Button
          type="primary"
          icon={<SendOutlined />}
          loading={sending}
          onClick={() => input.trim() && sendMessage(input)}
        />
        {sending ? (
          <Tooltip title="停止本轮生成">
            <Button icon={<StopOutlined />} onClick={() => abortRef.current?.abort()} />
          </Tooltip>
        ) : null}
      </div>

      <div className="interview-report-bar">
        {state?.allAnswered ? (
          <Button
            type="primary"
            ghost
            icon={<SoundOutlined />}
            onClick={generateReport}
            loading={reportStreaming}
          >
            {report ? "查看面试报告" : "生成面试报告"}
          </Button>
        ) : (
          <span className="report-hint">
            完成全部 {state?.totalAnswers ?? questionCount * 2} 次回答后可生成评估报告（当前 {answered}）
          </span>
        )}
        {report ? (
          <Button
            size="small"
            icon={<ReloadOutlined />}
            onClick={generateReport}
            disabled={reportStreaming}
          >
            刷新
          </Button>
        ) : null}
      </div>

      {report?.reportContent ? (
        <div className="interview-report">
          <div className="report-header">
            <span>面试评估报告</span>
            {report.score != null ? <Tag color="gold">综合分 {report.score}/100</Tag> : null}
            {report.provider ? (
              <Tag>
                {report.provider}/{report.modelCode}
              </Tag>
            ) : null}
          </div>
          <pre className="report-content">{report.reportContent}</pre>
        </div>
      ) : null}
    </div>
  );
}

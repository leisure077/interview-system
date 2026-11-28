"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Button, Card, Spin, Tag, Typography, message } from "antd";
import { ArrowLeftOutlined, ReloadOutlined, RobotOutlined } from "@ant-design/icons";
import MoShi from "@/components/AiAssistant/MoShi";
import MessageList from "@/components/AiSolve/MessageList";
import Composer from "@/components/AiSolve/Composer";
import { getAgentSession } from "@/libs/agentStream";
import { useAgentChat } from "@/libs/useAgentChat";
import {
  PracticeMode,
  buildPracticeOpening,
  startPracticeSession,
} from "@/libs/practiceApi";
import { INTERVIEW_TOPICS, findInterviewTopic } from "@/constants/interviewTopics";
import "./practice.css";

const { Paragraph } = Typography;

/**
 * 专项练习房间：独立 AI 面试官（与悬浮解题 AI 不是同一个智能体）。
 * 会话按「模式 + 主题」缓存在 sessionStorage，刷新不重复建会话；
 * 首轮隐藏指令完成人设注入，用户只看到面试官的提问与点评。
 */
const PracticeRoom = () => {
  const router = useRouter();
  const searchParams = useSearchParams();
  const mode: PracticeMode = searchParams.get("mode") === "predict" ? "PREDICT" : "TOPIC";
  const topic = findInterviewTopic(searchParams.get("topic"));
  const existingSessionId = searchParams.get("sessionId") ?? "";
  /** 从「对话历史」进入：直接加载已有会话，不再新建、也不再自动开场 */
  const isHistory = Boolean(existingSessionId);
  const [sessionId, setSessionId] = useState(existingSessionId);
  const [starting, setStarting] = useState(false);
  const [reloadToken, setReloadToken] = useState(0);
  const initRef = useRef(false);

  const context = useMemo(() => {
    if (mode !== "PREDICT" || typeof window === "undefined") {
      return "";
    }
    return window.sessionStorage.getItem("interview:predictInput") ?? "";
  }, [mode]);

  const storageKey = `practice:v3:session:${mode}:${mode === "PREDICT" ? "predict" : topic.key}`;

  const chat = useAgentChat(sessionId);

  // 创建 / 复用会话
  useEffect(() => {
    if (existingSessionId) {
      setSessionId(existingSessionId);
      setStarting(false);
      initRef.current = true;
      return;
    }
    let cancelled = false;
    setSessionId("");
    initRef.current = false;
    const ensure = async () => {
      if (mode === "PREDICT" && !context) {
        message.warning("请先在面试频道填写岗位信息");
        router.replace("/interview");
        return;
      }
      setStarting(true);
      try {
        let id = sessionStorage.getItem(storageKey) ?? "";
        if (id) {
          try {
            const detail = await getAgentSession(id);
            // 老版本的空专项会话没有固定开场白，直接丢弃重建
            if (detail.provider === "mock" || (mode === "TOPIC" && !detail.messages?.length)) {
              id = "";
            }
          } catch {
            id = "";
          }
        }
        if (!id) {
          const started = await startPracticeSession({
            mode,
            topicKey: topic.key,
            context,
          });
          id = started.sessionId;
          sessionStorage.setItem(storageKey, id);
        }
        if (!cancelled) {
          setSessionId(id);
        }
      } catch (e) {
        if (!cancelled) {
          message.error((e as Error).message || "启动专项练习失败");
        }
      } finally {
        if (!cancelled) {
          setStarting(false);
        }
      }
    };
    ensure();
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [existingSessionId, storageKey, reloadToken, mode, topic.title, context, router]);

  // 仅面试押题需要首轮让模型生成；专项练习的开场白已由后端固定落库
  useEffect(() => {
    if (existingSessionId || !sessionId || !chat.session || chat.loading || initRef.current) {
      return;
    }
    const initKey = `practice:v3:init:${sessionId}`;
    if (sessionStorage.getItem(initKey)) {
      initRef.current = true;
      return;
    }
    if (chat.messages.length > 0 || mode === "TOPIC") {
      sessionStorage.setItem(initKey, "1");
      initRef.current = true;
      return;
    }
    initRef.current = true;
    sessionStorage.setItem(initKey, "1");
    chat.send(buildPracticeOpening(mode));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [existingSessionId, sessionId, chat.session, chat.loading, chat.messages.length, mode]);

  const restart = () => {
    if (sessionId) {
      sessionStorage.removeItem(`practice:v3:init:${sessionId}`);
    }
    sessionStorage.removeItem(storageKey);
    setReloadToken((token) => token + 1);
  };

  const title = isHistory
    ? chat.session?.title || "AI 面试官 · 历史对话"
    : mode === "PREDICT"
      ? "面试押题"
      : topic.title;
  const subtitle = isHistory
    ? "AI 面试官 · 可继续追问"
    : mode === "PREDICT"
      ? "AI 面试官 · 基于岗位信息生成押题"
      : `AI 面试官 · ${topic.desc}`;

  return (
    <div id="practicePage" className="max-width-content">
      <div className="practice-topbar">
        <Link href={isHistory ? "/ai/solve" : "/interview"} className="practice-back">
          <ArrowLeftOutlined /> {isHistory ? "返回对话历史" : "返回面试频道"}
        </Link>
        <Tag className="practice-agent-tag" icon={<RobotOutlined />}>
          AI 面试官 · 独立智能体
        </Tag>
      </div>

      <div className="practice-room">
        <aside className="practice-rail">
          <div className="practice-rail-title">专项练习</div>
          <div className="practice-rail-list">
            {INTERVIEW_TOPICS.map((item) => (
              <button
                key={item.key}
                type="button"
                className={`practice-rail-item${!isHistory && mode === "TOPIC" && item.key === topic.key ? " active" : ""}`}
                onClick={() => router.push(`/interview/practice?topic=${item.key}`)}
              >
                <span className="practice-rail-icon" style={{ background: item.accent }}>
                  {item.icon}
                </span>
                <span className="practice-rail-copy">
                  <span className="practice-rail-name">{item.title}</span>
                  <span className="practice-rail-desc">{item.desc}</span>
                </span>
              </button>
            ))}
          </div>
          <Card className="practice-rail-note" bordered={false}>
            <div className="practice-rail-note-title">和解题 AI 有什么不同？</div>
            <Paragraph className="practice-rail-note-text">
              悬浮解题 AI 绑定具体题目，给提示与题解；这里由 AI 面试官带你练表达、点评回答并追问。
            </Paragraph>
          </Card>
        </aside>

        <section className="practice-chat">
          <div className="practice-chat-head">
            <div className="practice-chat-id">
              <span className="practice-chat-avatar">
                <MoShi mood={chat.sending ? "thinking" : "idle"} size={40} />
              </span>
              <div>
                <div className="practice-chat-title">{title}</div>
                <div className="practice-chat-sub">{subtitle}</div>
              </div>
            </div>
            <div className="practice-chat-actions">
              {typeof chat.remainingTurns === "number" && (
                <span className="practice-quota">今日剩余 {chat.remainingTurns} 轮</span>
              )}
              {isHistory ? (
                <Button size="small" onClick={() => router.push("/interview")}>
                  新建练习
                </Button>
              ) : (
                <Button size="small" icon={<ReloadOutlined />} onClick={restart} disabled={starting}>
                  重新开始
                </Button>
              )}
            </div>
          </div>

          {mode === "PREDICT" && context ? (
            <div className="practice-context">
              <RichContext text={context} />
            </div>
          ) : null}

          <div className="practice-chat-body">
            {starting || chat.loading ? (
              <div className="practice-loading">
                <Spin tip="正在接通 AI 面试官…" />
              </div>
            ) : (
              <MessageList
                messages={chat.messages}
                streamingText={chat.streamingText}
                sending={chat.sending}
                emptyText={`即将开始【${title}】专项练习`}
                thinkingText={mode === "PREDICT" ? "面试官正在整理押题" : "面试官正在准备下一个问题"}
              />
            )}
          </div>

          <div className="practice-chat-foot">
            <Composer sending={chat.sending} disabled={starting || !sessionId} onSend={chat.send} onStop={chat.stop} />
            <div className="practice-chat-tip">
              Enter 发送，Shift + Enter 换行；回答越具体，面试官点评越有针对性。
            </div>
          </div>
        </section>
      </div>
    </div>
  );
};

/** 押题上下文摘要：过长时折叠显示 */
const RichContext = ({ text }: { text: string }) => {
  const [expanded, setExpanded] = useState(false);
  const truncated = text.length > 120 && !expanded;
  return (
    <div className="practice-context-inner">
      <span className="practice-context-label">岗位信息</span>
      <span className="practice-context-text">
        {truncated ? `${text.slice(0, 120)}…` : text}
      </span>
      {text.length > 120 ? (
        <Button type="link" size="small" onClick={() => setExpanded((prev) => !prev)}>
          {expanded ? "收起" : "展开"}
        </Button>
      ) : null}
    </div>
  );
};

export default PracticeRoom;

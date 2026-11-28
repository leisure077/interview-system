"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Button, Card, Col, Divider, message, Modal, Row, Space, Typography } from "antd";
import { CheckCircleOutlined, ReloadOutlined } from "@ant-design/icons";
import Link from "next/link";
import MessageList from "./MessageList";
import ToolCallTimeline from "./ToolCallTimeline";
import HintLevelSelect from "./HintLevelSelect";
import Composer from "./Composer";
import {
  AgentChatMessage,
  AgentSessionDetail,
  AgentStepItem,
  finishAgentSession,
  getAgentQuota,
  getAgentSession,
  sendAgentMessage,
  stopAgentSession,
} from "@/libs/agentStream";

interface Props {
  sessionId: string;
}

/**
 * AI 题解陪练面板：会话详情 + 对话 + 工具时间线 + 提示分级 + 停止/结束。
 * 断线恢复靠「重新拉取会话详情」，流式状态只保存在本组件内。
 */
const AiSolve = ({ sessionId }: Props) => {
  const [session, setSession] = useState<AgentSessionDetail>();
  const [messages, setMessages] = useState<AgentChatMessage[]>([]);
  const [steps, setSteps] = useState<AgentStepItem[]>([]);
  const [streamingText, setStreamingText] = useState("");
  const [sending, setSending] = useState(false);
  const [hintLevel, setHintLevel] = useState(0);
  const [remainingTurns, setRemainingTurns] = useState<number>();
  const abortRef = useRef<AbortController>();
  const streamRef = useRef("");
  const startRef = useRef(Date.now());
  const isChat = session?.type === "CHAT";

  const load = useCallback(async () => {
    try {
      const detail = await getAgentSession(sessionId);
      setSession(detail);
      setMessages(detail.messages ?? []);
      setSteps(detail.steps ?? []);
      setHintLevel(detail.hintLevel ?? 0);
    } catch (e) {
      message.error((e as Error).message || "加载会话失败");
    }
  }, [sessionId]);

  useEffect(() => {
    startRef.current = Date.now();
    load();
    getAgentQuota()
      .then((quota) => setRemainingTurns(quota.remainingTurns))
      .catch(() => undefined);
  }, [load]);

  const send = async (content: string) => {
    const clientMsgId = `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
    setMessages((prev) => [...prev, { role: "USER", content }]);
    setStreamingText("");
    streamRef.current = "";
    setSending(true);
    const controller = new AbortController();
    abortRef.current = controller;
    await sendAgentMessage(
      sessionId,
      { clientMsgId, content, hintLevel },
      {
        onDelta: (text) => {
          streamRef.current += text;
          setStreamingText(streamRef.current);
        },
        onStep: (step) => setSteps((prev) => [...prev, step]),
        onDone: async () => {
          setSending(false);
          abortRef.current = undefined;
          // 先清掉流式缓存再重新拉会话，否则会同时渲染「生成中」气泡和已落库的答复
          setStreamingText("");
          streamRef.current = "";
          await load();
          getAgentQuota()
            .then((quota) => setRemainingTurns(quota.remainingTurns))
            .catch(() => undefined);
        },
        onFailed: (text) => {
          setSending(false);
          abortRef.current = undefined;
          if (streamRef.current) {
            setMessages((prev) => [...prev, { role: "ASSISTANT", content: streamRef.current }]);
          }
          setStreamingText("");
          message.error(text);
        },
        onQuotaWarning: (text) => {
          setSending(false);
          setStreamingText("");
          streamRef.current = "";
          Modal.warning({ title: "额度不足", content: text });
        },
        onConnectionError: () => {
          setSending(false);
          setStreamingText("");
          message.error("连接中断，请刷新页面后重试");
        },
      },
      controller.signal,
    );
  };

  const stop = async () => {
    try {
      await stopAgentSession(sessionId);
    } catch {
      // 停止标记失败也要中断前端接收
    }
    abortRef.current?.abort();
    abortRef.current = undefined;
    setSending(false);
    if (streamRef.current) {
      setMessages((prev) => [...prev, { role: "ASSISTANT", content: streamRef.current }]);
      setStreamingText("");
    }
    message.info("已停止生成");
  };

  const finish = (solved: boolean) => {
    const startedAt = startRef.current;
    finishAgentSession(sessionId, solved, Date.now() - startedAt)
      .then((result) => {
        Modal.success({ title: "陪练小结", content: result.review });
        load();
      })
      .catch((e) => message.error((e as Error).message || "结束会话失败"));
  };

  const confirmFinish = () => {
    Modal.confirm({
      title: "结束本次陪练",
      content: "是否已经解决这道题？选择后会生成陪练记录。",
      okText: "已解决",
      cancelText: "未解决",
      onOk: () => finish(true),
      onCancel: () => finish(false),
    });
  };

  return (
    <Row gutter={16} style={{ padding: 16 }}>
      <Col xs={24} lg={isChat ? 24 : 16}>
        <Card
          title={
            <Space wrap>
              <Link href={isChat ? "/ai/chat" : "/ai/solve"}>{isChat ? "AI 对话" : "AI 陪练"}</Link>
              <Divider type="vertical" />
              <span>{session?.title || (isChat ? "新对话" : `题目 ${session?.questionId ?? ""}`)}</span>
            </Space>
          }
          extra={
            <Space>
              <Button icon={<ReloadOutlined />} onClick={load}>
                刷新
              </Button>
              {!isChat && (
                <Button type="primary" icon={<CheckCircleOutlined />} onClick={confirmFinish}>
                  结束陪练
                </Button>
              )}
            </Space>
          }
        >
          <Space direction="vertical" size={16} style={{ width: "100%" }}>
            {!isChat && (
              <Row justify="space-between" align="middle">
                <HintLevelSelect value={hintLevel} onChange={setHintLevel} disabled={sending} />
                {typeof remainingTurns === "number" && (
                  <Typography.Text type="secondary">今日剩余 {remainingTurns} 轮</Typography.Text>
                )}
              </Row>
            )}
            <MessageList
              messages={messages}
              streamingText={streamingText}
              sending={sending}
              emptyText={isChat ? "发条消息开始对话吧" : "发条消息开始陪练吧"}
              thinkingText={isChat ? "墨师正在组织语言" : "墨师正在翻看题解"}
            />
            <Composer sending={sending} onSend={send} onStop={stop} />
          </Space>
        </Card>
      </Col>
      {!isChat && (
        <Col xs={24} lg={8}>
          <Card title="工具时间线" size="small">
            <ToolCallTimeline steps={steps} />
          </Card>
        </Col>
      )}
    </Row>
  );
};

export default AiSolve;

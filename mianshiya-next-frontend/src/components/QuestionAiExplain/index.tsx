"use client";
import { useEffect, useRef, useState } from "react";
import { Alert, Button, Card, Space, Tag } from "antd";
import Text from "antd/es/typography/Text";
import { useSelector } from "react-redux";
import { RootState } from "@/stores";
import MdViewer from "@/components/MdViewer";
import { AiExplainMeta, openAiExplainStream } from "@/libs/aiStream";
import "./index.css";

interface Props {
  questionId: number;
}

/**
 * 每 120ms 落一次正文。
 * 真实模型一秒能推几十上百个增量，而 Markdown 每次 state 变化都要整篇重解析；
 * 逐块 setState 会把主线程占满，看着反而是卡的。
 */
const FLUSH_INTERVAL_MILLIS = 120;

/**
 * AI 讲解卡片：点一下把讲解按流式打出来，再点一次秒出（服务端已经把结果缓存了）
 */
const QuestionAiExplain = (props: Props) => {
  const { questionId } = props;
  const loginUser = useSelector((state: RootState) => state.loginUser);
  const [content, setContent] = useState("");
  const [meta, setMeta] = useState<AiExplainMeta | null>(null);
  const [streaming, setStreaming] = useState(false);
  const [error, setError] = useState("");
  const closeRef = useRef<(() => void) | null>(null);
  const bufferRef = useRef("");
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const dropBuffer = () => {
    if (timerRef.current) {
      clearTimeout(timerRef.current);
      timerRef.current = null;
    }
    flush();
  };

  // 断流：组件卸载和切题目都要断，不然上一题的尾巴会拼进这一题的正文
  useEffect(() => {
    return () => {
      closeRef.current?.();
      closeRef.current = null;
      if (timerRef.current) {
        clearTimeout(timerRef.current);
        timerRef.current = null;
      }
    };
  }, [questionId]);

  if (!loginUser.id) {
    return null;
  }

  /**
   * 取出并清空缓冲。
   * 必须先取成局部变量再交给 setState：updater 可能在渲染阶段才执行，
   * 那时 ref 已经被下一块覆盖，直接引用会丢字（实测一段 195 字只渲染出 133 字）。
   */
  const takeBuffer = () => {
    const pending = bufferRef.current;
    bufferRef.current = "";
    return pending;
  };

  const flush = () => {
    const pending = takeBuffer();
    if (pending) {
      setContent((prev) => prev + pending);
    }
  };

  const stop = () => {
    closeRef.current?.();
    closeRef.current = null;
    setStreaming(false);
  };

  const start = () => {
    stop();
    setError("");
    setMeta(null);
    setContent("");
    bufferRef.current = "";
    setStreaming(true);
    closeRef.current = openAiExplainStream(questionId, {
      onDelta: (text) => {
        bufferRef.current += text;
        if (!timerRef.current) {
          timerRef.current = setTimeout(() => {
            timerRef.current = null;
            flush();
          }, FLUSH_INTERVAL_MILLIS);
        }
      },
      onDone: (nextMeta) => {
        dropBuffer();
        closeRef.current = null;
        setStreaming(false);
        setMeta(nextMeta);
      },
      onFailed: (message) => {
        dropBuffer();
        closeRef.current = null;
        setStreaming(false);
        setError(message);
      },
      onConnectionError: () => {
        dropBuffer();
        closeRef.current = null;
        setStreaming(false);
        setError("连不上讲解服务，请确认后端已启动");
      },
    });
  };

  return (
    <Card
      title="AI 讲解"
      style={{ marginTop: 16 }}
      extra={
        meta ? (
          <Space size="small">
            {meta.provider === "fallback" ? (
              <Tag color="warning">AI 已被熔断，以下为题库自带题解</Tag>
            ) : meta.provider === "mock" ? (
              // 默认 provider 就是 mock：本地模板拼出来的占位内容，不带任何模型知识。
              // 之前它和真实 provider 一样只显示一个灰标签，用户会当成 AI 讲解去背。
              <Tag color="warning">本地模板占位内容，未接真实模型</Tag>
            ) : (
              <Tag>{`${meta.provider ?? "-"} / ${meta.modelCode ?? "-"}`}</Tag>
            )}
            {meta.outputTokens ? (
              <Tag>{`token 入 ${meta.inputTokens ?? 0} 出 ${meta.outputTokens ?? 0}`}</Tag>
            ) : null}
            {meta.costMs ? <Tag>{`生成 ${meta.costMs}ms`}</Tag> : null}
          </Space>
        ) : null
      }
    >
      <Space direction="vertical" size="middle" style={{ width: "100%" }}>
        {!content && !streaming ? (
          <Text type="secondary">
            讲解按题面生成，第一次要等生成完；结果会落库并缓存，同一道题再点就是秒出。
          </Text>
        ) : null}
        {content ? (
          <div className="ai-explain-body">
            <MdViewer value={content} />
            {streaming ? <span className="ai-explain-cursor" /> : null}
          </div>
        ) : null}
        {error ? <Alert type="error" showIcon message={error} /> : null}
        <Space>
          <Button type="primary" onClick={start} disabled={streaming}>
            让 AI 讲讲
          </Button>
          {streaming ? <Button onClick={stop}>停止</Button> : null}
        </Space>
      </Space>
    </Card>
  );
};

export default QuestionAiExplain;

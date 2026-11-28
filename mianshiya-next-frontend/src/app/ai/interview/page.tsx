"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Button, Card, Form, InputNumber, Select, Space, Tag, Typography, Upload, message } from "antd";
import { FileTextOutlined, UploadOutlined } from "@ant-design/icons";
import InterviewRoom from "@/components/InterviewRoom";
import MdViewer from "@/components/MdViewer";
import {
  InterviewStartResult,
  ResumeParseResult,
  parseResume,
  startInterview,
  streamResumeAnalysis,
} from "@/libs/interviewApi";

const ACCEPTED_RESUME_SUFFIXES = [".pdf", ".docx", ".txt", ".md", ".markdown"];

const MAX_RESUME_FILE_SIZE = 5 * 1024 * 1024;

const POSITION_OPTIONS = [
  "Java 后端",
  "前端开发",
  "算法工程师",
  "测试开发",
  "产品经理",
].map((p) => ({ label: p, value: p }));

const TAG_OPTIONS = [
  "Java",
  "MySQL",
  "Redis",
  "Spring",
  "MQ",
  "网络",
  "操作系统",
  "分布式",
  "Git",
  "Linux",
].map((t) => ({ label: t, value: t }));

/**
 * AI 模拟面试：开题配置 → 面试房间（语音/文字）→ 评估报告。
 */
export default function AiInterviewPage() {
  const [form] = Form.useForm();
  const [starting, setStarting] = useState(false);
  const [plan, setPlan] = useState<InterviewStartResult | null>(null);
  const [resume, setResume] = useState<ResumeParseResult | null>(null);
  const [resumeParsing, setResumeParsing] = useState(false);
  const [analysis, setAnalysis] = useState("");
  const [analysisStreaming, setAnalysisStreaming] = useState(false);
  const [analysisError, setAnalysisError] = useState<string | null>(null);
  const analysisAbortRef = useRef<AbortController | null>(null);

  /** 开题前先做一次简历诊断：流式输出亮点 / 风险 / 匹配度 / 面试重点 */
  const runAnalysis = useCallback(
    async (target: ResumeParseResult) => {
      analysisAbortRef.current?.abort();
      const controller = new AbortController();
      analysisAbortRef.current = controller;
      setAnalysis("");
      setAnalysisError(null);
      setAnalysisStreaming(true);
      const position = (form.getFieldValue("position") as string) || "通用研发岗位";
      try {
        await streamResumeAnalysis(
          target.text,
          position,
          {
            onDelta: (delta) => setAnalysis((prev) => prev + delta),
            onDone: () => setAnalysisStreaming(false),
            onFailed: (msg) => {
              setAnalysisError(msg);
              setAnalysisStreaming(false);
            },
            onConnectionError: () => {
              setAnalysisError("网络异常，简历分析已中断，可点击「重新分析」重试");
              setAnalysisStreaming(false);
            },
          },
          controller.signal,
        );
      } finally {
        // 被新一次分析取消时，不要把新一轮的「分析中」状态关掉
        if (analysisAbortRef.current === controller) {
          setAnalysisStreaming(false);
        }
      }
    },
    [form],
  );

  useEffect(() => () => analysisAbortRef.current?.abort(), []);

  const clearResume = () => {
    analysisAbortRef.current?.abort();
    setResume(null);
    setAnalysis("");
    setAnalysisError(null);
    setAnalysisStreaming(false);
  };

  const handleResume = async (file: File) => {
    const fileName = file.name.toLowerCase();
    if (!ACCEPTED_RESUME_SUFFIXES.some((suffix) => fileName.endsWith(suffix))) {
      message.error("仅支持 PDF / Word(docx) / TXT / Markdown 格式");
      return Upload.LIST_IGNORE;
    }
    if (file.size > MAX_RESUME_FILE_SIZE) {
      message.error("简历文件不能超过 5MB");
      return Upload.LIST_IGNORE;
    }
    setResumeParsing(true);
    try {
      const parsed = await parseResume(file);
      setResume(parsed);
      message.success(`简历已解析：${parsed.charCount} 字${parsed.truncated ? "（超长已截断）" : ""}`);
    } catch (e) {
      message.error((e as Error).message || "简历解析失败");
    } finally {
      setResumeParsing(false);
    }
    // 阻止 antd 自己发请求，解析走我们自己的接口
    return Upload.LIST_IGNORE;
  };

  const start = async () => {
    try {
      const values = await form.validateFields();
      setStarting(true);
      const result = await startInterview(
        values.position,
        values.questionCount,
        values.tags,
        resume ? { text: resume.text, fileName: resume.fileName } : undefined,
      );
      setPlan(result);
      message.success("面试已开题，请开始作答");
    } catch (e) {
      if ((e as Error).message) {
        message.error((e as Error).message);
      }
    } finally {
      setStarting(false);
    }
  };

  if (plan) {
    return (
      <div className="ai-interview-page">
        <InterviewRoom
          plan={plan}
          onExit={() => {
            setPlan(null);
          }}
        />
      </div>
    );
  }

  return (
    <div className="ai-interview-page">
      <Card title="AI 模拟面试 · 开题配置" style={{ maxWidth: 640, margin: "24px auto" }}>
        <Typography.Paragraph type="secondary">
          墨师将以面试官身份进行 {`{题目数} × 2`} 轮问答（每题主回答 + 一次追问），
          全部结束后生成结构化评估报告。支持语音作答（浏览器原生语音识别，Chrome/Edge 推荐），
          语音不可用时自动降级为文字输入；面试官回答支持分句流式语音播报。
          可选上传简历：面试开始时墨师会先结合简历做诊断（亮点 / 缺失 / 匹配度），并直接提出第一题；
          墨师会优先抽简历相关技术栈的题目，并结合项目经历追问、在报告里评估简历匹配度。
        </Typography.Paragraph>
        <Form form={form} layout="vertical" initialValues={{ position: "Java 后端", questionCount: 3 }}>
          <Form.Item
            name="position"
            label="面试岗位"
            rules={[{ required: true, message: "请输入岗位名称" }]}
          >
            <Select options={POSITION_OPTIONS} showSearch allowClear placeholder="选择或输入岗位" />
          </Form.Item>
          <Form.Item
            label="简历（可选）"
            extra="上传后优先按简历里的技术栈抽题，并结合简历项目追问；不传则按岗位与标签抽题"
          >
            {resume ? (
              <Space wrap>
                <Tag icon={<FileTextOutlined />} color="green">
                  {resume.fileName}（{resume.charCount} 字{resume.truncated ? "，已截断" : ""}）
                </Tag>
                <Button size="small" onClick={clearResume}>
                  移除
                </Button>
              </Space>
            ) : (
              <Space wrap>
                <Upload
                  accept={ACCEPTED_RESUME_SUFFIXES.join(",")}
                  showUploadList={false}
                  beforeUpload={handleResume}
                  disabled={resumeParsing}
                >
                  <Button icon={<UploadOutlined />} loading={resumeParsing}>
                    选择简历文件
                  </Button>
                </Upload>
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  支持 PDF / Word(docx) / TXT / Markdown，≤ 5MB
                </Typography.Text>
              </Space>
            )}
          </Form.Item>
          {resume ? (
            <div
              style={{
                marginBottom: 16,
                border: "1px solid #e5e7eb",
                borderRadius: 8,
                padding: "10px 12px",
                background: "#fafcfa",
              }}
            >
              <div
                style={{
                  display: "flex",
                  justifyContent: "space-between",
                  alignItems: "center",
                  marginBottom: 6,
                }}
              >
                <Typography.Text strong>AI 简历分析</Typography.Text>
                {analysisStreaming ? (
                  <Tag color="processing">分析中…</Tag>
                ) : (
                  <Button size="small" disabled={!resume} onClick={() => runAnalysis(resume)}>
                    {analysis ? "重新分析" : "分析简历"}
                  </Button>
                )}
              </div>
              <div style={{ maxHeight: 280, overflowY: "auto" }}>
                {analysisError ? (
                  <Typography.Text type="danger">{analysisError}</Typography.Text>
                ) : analysis ? (
                  <MdViewer value={analysis} />
                ) : (
                  <Typography.Text type="secondary">
                    面试开始时墨师会先结合简历做诊断、然后直接提出第一题；也可以点「分析简历」提前预览。
                  </Typography.Text>
                )}
              </div>
            </div>
          ) : null}
          <Form.Item name="tags" label="题目范围（标签，可多选，留空表示全题库）">
            <Select options={TAG_OPTIONS} mode="multiple" allowClear placeholder="如：MySQL、Redis" />
          </Form.Item>
          <Form.Item
            name="questionCount"
            label="题目数量"
            rules={[{ required: true, message: "请选择题目数量" }]}
          >
            <InputNumber min={1} max={5} style={{ width: 120 }} />
          </Form.Item>
          <Button type="primary" size="large" block loading={starting} onClick={start}>
            开始面试
          </Button>
        </Form>
      </Card>
    </div>
  );
}

"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import {
  Button,
  Card,
  Empty,
  List,
  message,
  Popconfirm,
  Tabs,
  Tag,
  Typography,
} from "antd";
import {
  ArrowRightOutlined,
  BookOutlined,
  DeleteOutlined,
  HistoryOutlined,
  RobotOutlined,
  SolutionOutlined,
} from "@ant-design/icons";
import {
  AgentSessionDetail,
  deleteAgentSession,
  listAgentSessions,
} from "@/libs/agentStream";
import "./index.css";

const { Paragraph, Title } = Typography;

type HistoryTab = "SOLVE" | "INTERVIEW";

const PAGE_SIZE = 8;

const pad = (value: number) => String(value).padStart(2, "0");

const formatTime = (value?: string) => {
  if (!value) {
    return "刚刚";
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
};

const timeOf = (record: AgentSessionDetail) =>
  new Date(record.updateTime || record.createTime || 0).getTime();

const linkOf = (record: AgentSessionDetail) => {
  if (record.type === "SOLVE") {
    return `/ai/solve/${record.id}`;
  }
  if (record.type === "BANK") {
    // 带上会话 id，题目大全的墨师面板会接着这个会话聊
    return `/questions?session=${record.id}`;
  }
  return `/interview/practice?sessionId=${record.id}`;
};

const fallbackTitle = (record: AgentSessionDetail) => {
  if (record.type === "SOLVE") {
    return "解题对话";
  }
  if (record.type === "INTERVIEW") {
    return "AI 模拟面试";
  }
  if (record.type === "BANK") {
    return "题库推荐";
  }
  return "面试专项练习";
};

const typeMeta = (record: AgentSessionDetail) => {
  if (record.type === "SOLVE") {
    return { label: "解题 AI", icon: <SolutionOutlined />, className: "is-solve" };
  }
  if (record.type === "INTERVIEW") {
    return { label: "模拟面试", icon: <RobotOutlined />, className: "is-interview" };
  }
  if (record.type === "BANK") {
    return { label: "题库推荐", icon: <BookOutlined />, className: "is-bank" };
  }
  const isPredict = (record.title ?? "").includes("押题");
  return {
    label: isPredict ? "面试押题" : "专项练习",
    icon: <RobotOutlined />,
    className: "is-practice",
  };
};

/**
 * 对话历史：把解题 AI 与面试 AI 分开，只展示用户关心的标题、类型与时间。
 * 状态、提示级别、消息数、token 等后端字段不再暴露到界面。
 */
export default function AiSolveListPage() {
  const [activeTab, setActiveTab] = useState<HistoryTab>("SOLVE");
  const [records, setRecords] = useState<AgentSessionDetail[]>([]);
  const [loading, setLoading] = useState(false);
  const [current, setCurrent] = useState(1);

  const load = useCallback(async (tab: HistoryTab) => {
    setLoading(true);
    try {
      const results =
        tab === "SOLVE"
          ? [await listAgentSessions(1, 50, "SOLVE")]
          : await Promise.all([
              listAgentSessions(1, 50, "PRACTICE"),
              listAgentSessions(1, 50, "INTERVIEW"),
              listAgentSessions(1, 50, "BANK"),
            ]);
      const merged = results
        .flatMap((result) => result.records ?? [])
        .sort((a, b) => timeOf(b) - timeOf(a));
      setRecords(merged);
      setCurrent(1);
    } catch (e) {
      message.error((e as Error).message || "加载对话失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load(activeTab);
  }, [activeTab, load]);

  const remove = async (id: string) => {
    try {
      await deleteAgentSession(id);
      message.success("已删除");
      load(activeTab);
    } catch (e) {
      message.error((e as Error).message || "删除失败");
    }
  };

  return (
    <div id="historyPage" className="max-width-content">
      <section className="history-hero">
        <div className="history-hero-main">
          <Tag className="history-eyebrow" icon={<HistoryOutlined />}>
            AI CONVERSATIONS
          </Tag>
          <div className="history-hero-head">
            <Title level={2} className="history-title">
              对话历史
            </Title>
            <div className="history-hero-actions">
              <Link href="/questions">
                <Button size="large" icon={<SolutionOutlined />}>
                  去题库挑题
                </Button>
              </Link>
              <Link href="/interview">
                <Button type="primary" size="large" icon={<RobotOutlined />}>
                  AI 模拟面试
                </Button>
              </Link>
            </div>
          </div>
          <Paragraph className="history-desc">
            解题 AI 和面试 AI 的会话都收在这里，点开即可继续。
          </Paragraph>
        </div>
      </section>

      <Card className="history-card" bordered={false}>
        <Tabs
          activeKey={activeTab}
          onChange={(key) => setActiveTab(key as HistoryTab)}
          items={[
            { key: "SOLVE", label: "解题 AI" },
            { key: "INTERVIEW", label: "面试 AI" },
          ]}
        />
        <Paragraph type="secondary" className="history-hint">
          {activeTab === "SOLVE"
            ? "在题目详情页点击「AI 陪练」即可新建解题对话。"
            : "专项练习、面试押题、模拟面试和题库推荐的对话都会出现在这里。"}
        </Paragraph>
        <List
          loading={loading}
          dataSource={records}
          locale={{ emptyText: <Empty description="还没有对话，去开始一次练习吧" /> }}
          pagination={
            records.length > PAGE_SIZE
              ? {
                  current,
                  pageSize: PAGE_SIZE,
                  total: records.length,
                  showSizeChanger: false,
                  onChange: setCurrent,
                }
              : false
          }
          renderItem={(record) => {
            const meta = typeMeta(record);
            const href = linkOf(record);
            return (
              <List.Item
                className="history-item"
                actions={[
                  <Link key="open" href={href}>
                    <Button type="link" size="small">
                      继续 <ArrowRightOutlined />
                    </Button>
                  </Link>,
                  <Popconfirm
                    key="delete"
                    title="删除后不可恢复，确认删除？"
                    onConfirm={() => remove(record.id)}
                  >
                    <Button type="link" size="small" danger icon={<DeleteOutlined />}>
                      删除
                    </Button>
                  </Popconfirm>,
                ]}
              >
                <List.Item.Meta
                  avatar={
                    <span className={`history-avatar ${meta.className}`}>{meta.icon}</span>
                  }
                  title={
                    <Link href={href} className="history-item-title">
                      {record.title?.trim() || record.preview || fallbackTitle(record)}
                    </Link>
                  }
                  description={
                    <span className="history-item-meta">
                      <Tag className="history-type-tag">{meta.label}</Tag>
                      {record.title?.trim() && record.preview ? (
                        <span className="history-preview" title={record.preview}>
                          {record.preview}
                        </span>
                      ) : null}
                      <span className="history-time">
                        {formatTime(record.updateTime || record.createTime)}
                      </span>
                    </span>
                  }
                />
              </List.Item>
            );
          }}
        />
      </Card>
    </div>
  );
}

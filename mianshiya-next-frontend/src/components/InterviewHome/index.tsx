"use client";

import { useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import {
  ArrowRightOutlined,
  BookOutlined,
  BulbOutlined,
  FireOutlined,
  RobotOutlined,
  SearchOutlined,
  ThunderboltOutlined,
} from "@ant-design/icons";
import Button from "antd/es/button";
import Card from "antd/es/card";
import Empty from "antd/es/empty";
import Input from "antd/es/input";
import Select from "antd/es/select";
import Space from "antd/es/space";
import Tabs from "antd/es/tabs";
import Tag from "antd/es/tag";
import Typography from "antd/es/typography";
import message from "antd/es/message";
import MoShi from "@/components/AiAssistant/MoShi";
import { INTERVIEW_TOPICS } from "@/constants/interviewTopics";

const { TextArea } = Input;
const { Paragraph, Title } = Typography;

interface Props {
  questionBankList: API.QuestionBankVO[];
}

const JOB_FILTERS = [
  { label: "全部岗位", value: "all", keywords: [] as string[] },
  { label: "Java 后端", value: "java", keywords: ["java", "后端", "spring"] },
  { label: "前端开发", value: "frontend", keywords: ["前端", "js", "react", "vue"] },
  { label: "算法工程师", value: "algorithm", keywords: ["算法", "ai", "机器学习"] },
  { label: "测试开发", value: "qa", keywords: ["测试", "qa"] },
  { label: "产品经理", value: "product", keywords: ["产品"] },
];

/**
 * 面试频道首页：
 * - 模拟真题：把题库作为「模拟真题卷」，支持岗位筛选与关键词检索；
 * - AI 模拟面试：面试押题 + 专项练习（独立 AI 面试官智能体，区别于悬浮解题 AI）。
 */
const InterviewHome = ({ questionBankList }: Props) => {
  const router = useRouter();
  const [jobFilter, setJobFilter] = useState("all");
  const [keyword, setKeyword] = useState("");
  const [predictInput, setPredictInput] = useState("");

  const filteredBanks = useMemo(() => {
    const job = JOB_FILTERS.find((item) => item.value === jobFilter);
    const kw = keyword.trim().toLowerCase();
    return questionBankList.filter((bank) => {
      const plain = `${bank.title ?? ""} ${bank.description ?? ""}`.toLowerCase();
      const matchJob = !job || job.keywords.length === 0 || job.keywords.some((k) => plain.includes(k));
      const matchKeyword = !kw || plain.includes(kw);
      return matchJob && matchKeyword;
    });
  }, [questionBankList, jobFilter, keyword]);

  const startPredict = () => {
    const input = predictInput.trim();
    if (!input) {
      message.warning("请先填写岗位名称 / 公司名称 / 岗位描述");
      return;
    }
    try {
      sessionStorage.setItem("interview:predictInput", input);
    } catch {
      /* ignore */
    }
    router.push("/interview/practice?mode=predict");
  };

  const openPractice = (topicKey = INTERVIEW_TOPICS[0].key) => {
    router.push(`/interview/practice?topic=${topicKey}`);
  };

  const paperTab = (
    <div className="paper-panel">
      <div className="paper-toolbar">
        <Select
          className="paper-job-select"
          value={jobFilter}
          onChange={setJobFilter}
          options={JOB_FILTERS.map(({ label, value }) => ({ label, value }))}
        />
        <Input
          className="paper-search"
          allowClear
          prefix={<SearchOutlined />}
          placeholder="输入公司、岗位关键词"
          value={keyword}
          onChange={(e) => setKeyword(e.target.value)}
        />
      </div>
      {filteredBanks.length > 0 ? (
        <div className="paper-grid">
          {filteredBanks.map((bank) => (
            <Link key={bank.id} href={`/bank/${bank.id}`} className="paper-card">
              <div className="paper-logo">
                {bank.picture ? (
                  <img src={bank.picture} alt={bank.title ?? "题库"} />
                ) : (
                  <BookOutlined />
                )}
              </div>
              <div className="paper-copy">
                <div className="paper-title" title={bank.title}>
                  {bank.title}
                </div>
                <div className="paper-meta">
                  题目数：{bank.questionPage?.total ?? "—"}
                </div>
              </div>
              <ArrowRightOutlined className="paper-arrow" />
            </Link>
          ))}
        </div>
      ) : (
        <Empty description={questionBankList.length === 0 ? "暂无模拟真题卷" : "没有匹配的真题卷，换个关键词试试"} />
      )}
    </div>
  );

  const aiTab = (
    <div className="ai-interview-panel">
      {/* 面试押题 */}
      <Card className="predict-card" bordered={false}>
        <div className="predict-head">
          <div>
            <div className="section-eyebrow">INTERVIEW PREDICTION</div>
            <Title level={4} className="predict-title">
              面试押题
            </Title>
            <Paragraph type="secondary" className="predict-desc">
              填写岗位 / 公司 / 岗位描述，AI 面试官会结合信息给出高概率面试题。
            </Paragraph>
          </div>
          <Tag className="predict-tag" icon={<FireOutlined />}>
            基于岗位 JD
          </Tag>
        </div>
        <div className="predict-body">
          <div className="predict-visual">
            <MoShi mood="idle" size={96} />
            <div className="predict-visual-copy">
              <span className="predict-visual-title">面试押题</span>
              <span className="predict-visual-sub">提前准备，临场更稳</span>
            </div>
            <div className="predict-bubble">把 JD 交给我</div>
          </div>
          <div className="predict-form">
            <TextArea
              className="predict-textarea"
              autoSize={{ minRows: 5, maxRows: 8 }}
              value={predictInput}
              onChange={(e) => setPredictInput(e.target.value)}
              placeholder="请输入【岗位名称 / 公司名称 / 岗位描述（JD）】，AI 会根据这些信息生成押题方案"
              maxLength={1000}
              showCount
            />
            <div className="predict-actions">
              <Button type="primary" size="large" icon={<ThunderboltOutlined />} onClick={startPredict}>
                生成面试押题
              </Button>
            </div>
          </div>
        </div>
      </Card>

      {/* 专项练习 */}
      <section className="practice-section">
        <div className="practice-heading">
          <div>
            <div className="section-eyebrow">SPECIAL TRAINING</div>
            <Title level={4} className="practice-title">
              专项练习
            </Title>
          </div>
          <Button type="link" onClick={() => openPractice()}>
            AI 助手 <ArrowRightOutlined />
          </Button>
        </div>
        <div className="practice-layout">
          <Card className="interviewer-card" bordered={false}>
            <div className="interviewer-portrait">
              <MoShi mood="idle" size={84} />
            </div>
            <div className="interviewer-name">AI 面试官</div>
            <div className="interviewer-slogan">
              你好～我是你的专属面试官
              <br />
              选一个专项开始练习吧
            </div>
            <Button type="primary" block onClick={() => openPractice()}>
              AI 助手 · 进入专项练习
            </Button>
          </Card>
          <div className="practice-grid">
            {INTERVIEW_TOPICS.map((topic) => (
              <button
                key={topic.key}
                type="button"
                className="practice-item"
                onClick={() => openPractice(topic.key)}
              >
                <span className="practice-icon" style={{ background: topic.accent }}>
                  {topic.icon}
                </span>
                <span className="practice-copy">
                  <span className="practice-item-title">
                    {topic.title}
                    {topic.badges.map((badge) => (
                      <Tag key={badge} className="practice-badge">
                        {badge}
                      </Tag>
                    ))}
                  </span>
                  <span className="practice-item-desc">{topic.desc}</span>
                </span>
                <ArrowRightOutlined className="practice-arrow" />
              </button>
            ))}
            <div className="practice-item practice-item-disabled">更多功能敬请期待</div>
          </div>
        </div>
      </section>

      {/* 完整模拟面试入口 */}
      <Card className="mock-interview-card" bordered={false}>
        <Space align="center" size={16}>
          <span className="mock-interview-icon">
            <RobotOutlined />
          </span>
          <div className="mock-interview-copy">
            <div className="mock-interview-title">完整 AI 模拟面试</div>
            <Paragraph type="secondary" className="mock-interview-desc">
              按岗位与标签抽取真题，AI 面试官逐题追问并生成评估报告，支持语音作答。
            </Paragraph>
          </div>
        </Space>
        <Link href="/ai/interview">
          <Button type="primary" ghost>
            开始模拟面试 <ArrowRightOutlined />
          </Button>
        </Link>
      </Card>
    </div>
  );

  return (
    <div id="interviewPage" className="max-width-content">
      <section className="interview-hero">
        <div>
          <Tag className="interview-hero-tag" icon={<BulbOutlined />}>
            面试训练场
          </Tag>
          <Title className="interview-hero-title">
            模拟面试，<span>把准备做在面试之前</span>
          </Title>
          <Paragraph className="interview-hero-desc">
            从历年模拟真题到岗位定向押题，再到 AI 模拟面试一对一带练，
            把每一次开口都变成可复用的经验。
          </Paragraph>
          <Space size={12} wrap>
            <Button type="primary" size="large" onClick={() => openPractice()}>
              进入AI专项练习 <ArrowRightOutlined />
            </Button>
            <Link href="/ai/interview">
              <Button size="large" icon={<RobotOutlined />}>
                完整模拟面试
              </Button>
            </Link>
          </Space>
        </div>
        <div className="interview-hero-stats">
          <div className="hero-stat-card">
            <strong>{questionBankList.length}</strong>
            <span>模拟真题卷</span>
          </div>
          <div className="hero-stat-card">
            <strong>{INTERVIEW_TOPICS.length}</strong>
            <span>专项练习</span>
          </div>
          <div className="hero-stat-card">
            <strong>AI</strong>
            <span>实时追问点评</span>
          </div>
        </div>
      </section>

      <Tabs
        className="interview-tabs"
        defaultActiveKey="papers"
        items={[
          { key: "papers", label: "模拟真题", children: paperTab },
          { key: "ai", label: "AI 模拟面试", children: aiTab },
        ]}
      />
    </div>
  );
};

export default InterviewHome;

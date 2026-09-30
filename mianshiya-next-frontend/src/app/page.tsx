import {
  ArrowRightOutlined,
  BookOutlined,
  CheckOutlined,
  CompassOutlined,
  SearchOutlined,
} from "@ant-design/icons";
import Button from "antd/es/button";
import Card from "antd/es/card";
import Empty from "antd/es/empty";
import Flex from "antd/es/flex";
import Space from "antd/es/space";
import Tag from "antd/es/tag";
import Title from "antd/es/typography/Title";
import Paragraph from "antd/es/typography/Paragraph";
import Link from "next/link";
import { listQuestionBankVoByPageUsingPost } from "@/api/questionBankController";
import { listQuestionVoByPageUsingPost } from "@/api/questionController";
import QuestionBankList from "@/components/QuestionBankList";
import QuestionList from "@/components/QuestionList";
import "./index.css";

// 本页面使用服务端渲染，禁用静态生成
export const dynamic = 'force-dynamic';

/**
 * 主页
 * @constructor
 */
export default async function HomePage() {
  let questionBankList: API.QuestionBankVO[] = [];
  let questionList: API.QuestionVO[] = [];
  let questionBankTotal = 0;
  let questionTotal = 0;
  let loadFailed = false;
  try {
    const res = await listQuestionBankVoByPageUsingPost({
      pageSize: 12,
      sortField: "createTime",
      sortOrder: "descend",
    });
    questionBankList = res.data?.records ?? [];
    questionBankTotal = res.data?.total ?? questionBankList.length;
  } catch {
    loadFailed = true;
  }

  try {
    const res = await listQuestionVoByPageUsingPost({
      pageSize: 12,
      sortField: "createTime",
      sortOrder: "descend",
    });
    questionList = res.data?.records ?? [];
    questionTotal = res.data?.total ?? questionList.length;
  } catch {
    loadFailed = true;
  }

  return (
    <div id="homePage" className="max-width-content">
      <section className="home-hero">
        <div className="hero-content">
          <Tag className="hero-tag" icon={<CompassOutlined />}>专业技术面试训练</Tag>
          <Title className="hero-title">
            把复杂的面试准备，<br /><span>变成清晰的进步。</span>
          </Title>
          <Paragraph className="hero-description">
            为认真对待职业成长的人打造。精选高频面试题，按知识体系组织内容，
            让每次练习都有目标、有沉淀、有反馈。
          </Paragraph>
          <Space size={12} wrap>
            <Link href="/questions"><Button type="primary" size="large">开始练习 <ArrowRightOutlined /></Button></Link>
            <Link href="/banks"><Button size="large" icon={<BookOutlined />}>浏览题库</Button></Link>
          </Space>
          <Flex className="hero-proof" gap={24} wrap>
            <span><CheckOutlined /> 系统化知识路径</span>
            <span><CheckOutlined /> 深度解析与题解</span>
            <span><CheckOutlined /> 可视化学习轨迹</span>
          </Flex>
        </div>
        <Card className="hero-panel" bordered={false}>
          <div className="panel-label">LEARNING OVERVIEW</div>
          <Title level={3}>稳定积累，自然抵达</Title>
          <Paragraph className="panel-description">建立自己的知识体系，比记住零散答案更重要。</Paragraph>
          <div className="hero-stat-grid">
            <div className="hero-stat"><strong>{questionBankTotal}</strong><span>精选题库</span></div>
            <div className="hero-stat"><strong>{questionTotal}</strong><span>面试题目</span></div>
            <div className="hero-stat"><strong>1</strong><span>今日目标</span></div>
          </div>
          <Link className="panel-link" href="/user/center">查看我的学习记录 <ArrowRightOutlined /></Link>
        </Card>
      </section>

      {loadFailed && <div className="home-notice">部分内容暂时未加载，请确认后端服务已启动后刷新页面。</div>}

      <section className="home-section">
        <Flex className="section-heading" justify="space-between" align="end">
          <div>
            <span className="section-eyebrow">CURATED COLLECTIONS</span>
            <Title level={2}>精选题库</Title>
            <Paragraph type="secondary">按技术方向组织知识点，建立完整的面试知识地图。</Paragraph>
          </div>
          <Link href="/banks">查看全部 <ArrowRightOutlined /></Link>
        </Flex>
        {questionBankList.length > 0 ? <QuestionBankList questionBankList={questionBankList.slice(0, 8)} /> : <Empty description="暂无题库" />}
      </section>

      <section className="home-section questions-section">
        <Flex className="section-heading" justify="space-between" align="end">
          <div>
            <span className="section-eyebrow">LATEST QUESTIONS</span>
            <Title level={2}>最近更新</Title>
            <Paragraph type="secondary">从一道题开始，持续积累可复用的解题思路。</Paragraph>
          </div>
          <Link href="/questions">搜索题目 <SearchOutlined /></Link>
        </Flex>
        {questionList.length > 0 ? <QuestionList questionList={questionList.slice(0, 8)} /> : <Empty description="暂无题目" />}
      </section>

    </div>
  );
}

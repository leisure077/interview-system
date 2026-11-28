import Title from "antd/es/typography/Title";
import Paragraph from "antd/es/typography/Paragraph";
import { searchQuestionVoByPageUsingPost } from "@/api/questionController";
import QuestionTable from "@/components/QuestionTable";
import BankRecommendPanel from "@/components/BankRecommendPanel";
import "./index.css";

/**
 * 题目列表页面：头部卡片 + 左侧筛选表格 + 右侧墨师题库推荐。
 * @constructor
 */
export default async function QuestionsPage({
  searchParams,
}: {
  searchParams: { q?: string };
}) {
  // 获取 url 的查询参数
  const { q: searchText } = searchParams;
  // 题目列表和总数
  let questionList: API.QuestionVO[] = [];
  let total = 0;

  try {
    const res = await searchQuestionVoByPageUsingPost({
      searchText,
      pageSize: 12,
      sortField: "createTime",
      sortOrder: "descend",
    });
    questionList = res.data?.records ?? [];
    total = res.data?.total ?? 0;
  } catch (e) {
    console.error("获取题目列表失败", e);
  }

  return (
    <div id="questionsPage" className="max-width-content">
      <section className="questions-hero">
        <div className="questions-hero-main">
          <span className="questions-eyebrow">QUESTION LIBRARY</span>
          <Title level={2} className="questions-hero-title">
            题目大全
          </Title>
          <Paragraph className="questions-hero-desc">
            按「做题类型」和「岗位」筛选真题；拿不准练什么，就让墨师按你的方向推荐题库。
          </Paragraph>
        </div>
        <div className="questions-hero-stats">
          <div className="questions-stat">
            <strong>{total}</strong>
            <span>真题总量</span>
          </div>
          <div className="questions-stat">
            <strong>2</strong>
            <span>筛选维度</span>
          </div>
          <div className="questions-stat">
            <strong>AI</strong>
            <span>题库推荐</span>
          </div>
        </div>
      </section>

      <div className="questions-body">
        <div className="questions-main">
          <QuestionTable
            defaultQuestionList={questionList}
            defaultTotal={total}
            defaultSearchParams={{
              title: searchText,
            }}
          />
        </div>
        <aside className="questions-aside">
          <BankRecommendPanel />
        </aside>
      </div>
    </div>
  );
}

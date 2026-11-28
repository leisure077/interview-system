import { listQuestionBankVoByPageUsingPost } from "@/api/questionBankController";
import InterviewHome from "@/components/InterviewHome";
import "./index.css";

// 题目数据实时变化，禁用静态生成
export const dynamic = "force-dynamic";

/**
 * 面试频道：模拟真题卷 + 面试押题 + 专项练习入口。
 */
export default async function InterviewPage() {
  let questionBankList: API.QuestionBankVO[] = [];
  try {
    const res = await listQuestionBankVoByPageUsingPost({
      pageSize: 24,
      sortField: "createTime",
      sortOrder: "descend",
    });
    questionBankList = res.data?.records ?? [];
  } catch (e) {
    console.error("获取模拟真题卷失败", e);
  }

  return <InterviewHome questionBankList={questionBankList} />;
}

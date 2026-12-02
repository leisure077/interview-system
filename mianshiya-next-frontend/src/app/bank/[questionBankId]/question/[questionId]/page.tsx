import { Flex } from "antd";
import { getQuestionBankVoByIdUsingGet } from "@/api/questionBankController";
import { getQuestionVoByIdUsingGet } from "@/api/questionController";
import { Content } from "antd/es/layout/layout";
import QuestionCard from "@/components/QuestionCard";
import BackToBankLink from "@/components/BackToBankLink";
import PracticeControls from "@/components/PracticeControls";
import BankToc from "./components/BankToc";
import QuestionNav from "./components/QuestionNav";
import "./index.css";

// 详情页数据依赖请求参数，显式标记为按需渲染：生产构建里会落成 ƒ (Dynamic)，不做构建期静态生成。
// 注意 Next 14 的 dev 模式仍会为该动态段 fork getStaticPathsWorker 计算静态参数，
// 本机该子进程稳定启动失败（Jest worker / EPIPE）→ 整个路由 500，属 dev 环境问题，
// 用 next build && next start 或释放内存后可绕开。
export const dynamic = "force-dynamic";

/**
 * 题库题目详情页
 * @constructor
 */
export default async function BankQuestionPage({
  params,
}: {
  params: { questionBankId: number; questionId: number };
}) {
  const { questionBankId, questionId } = params;

  // 获取题库详情
  let bank = undefined;
  try {
    const res = await getQuestionBankVoByIdUsingGet({
      id: questionBankId,
      needQueryQuestionList: true,
      // 可以自行扩展为分页实现
      pageSize: 200,
    });
    bank = res.data;
  } catch (e) {
    console.error("获取题库列表失败", e);
  }
  // 错误处理
  if (!bank) {
    return <div>获取题库详情失败，请刷新重试</div>;
  }

  // 获取题目详情
  let question = undefined;
  try {
    const res = await getQuestionVoByIdUsingGet({
      id: questionId,
    });
    question = res.data;
  } catch (e) {
    console.error("获取题目详情失败", e);
  }
  // 错误处理
  if (!question) {
    return <div>获取题目详情失败，请刷新重试</div>;
  }

  // 题目菜单列表
  const questionTocItems = (bank.questionPage?.records || []).map((q) => ({
    id: String(q.id),
    title: q.title || `题目 ${q.id}`,
  }));

  return (
    <div id="bankQuestionPage">
      <Flex gap={24} wrap>
        <BankToc
          bankId={questionBankId}
          bankTitle={bank.title || "题库"}
          items={questionTocItems}
          selectedId={String(question.id)}
        />
        <Content className="bank-question-content">
          <BackToBankLink bankId={questionBankId} bankTitle={bank.title} />
          <QuestionCard question={question} />
          <QuestionNav
            bankId={questionBankId}
            itemIds={questionTocItems.map((q) => q.id)}
            selectedId={String(question.id)}
          />
          <PracticeControls questionId={questionId} />
        </Content>
      </Flex>
    </div>
  );
}

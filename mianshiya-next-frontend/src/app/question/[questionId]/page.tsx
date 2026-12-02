import { getQuestionVoByIdUsingGet } from "@/api/questionController";
import QuestionCard from "@/components/QuestionCard";
import BackToBankLink from "@/components/BackToBankLink";
import PracticeControls from "@/components/PracticeControls";
// import QuestionAiExplain from "@/components/QuestionAiExplain";
// import QuestionAiPanel from "@/components/QuestionAiPanel";
import "./index.css";

// 详情页数据依赖请求参数，显式标记为按需渲染：生产构建里会落成 ƒ (Dynamic)，不做构建期静态生成。
// 注意 Next 14 的 dev 模式仍会为该动态段 fork getStaticPathsWorker 计算静态参数，
// 本机该子进程稳定启动失败（Jest worker / EPIPE）→ 整个路由 500，属 dev 环境问题，
// 用 next build && next start 或释放内存后可绕开。
export const dynamic = "force-dynamic";

/**
 * 题目详情页
 * @constructor
 */
export default async function QuestionPage({
  params,
}: {
  params: { questionId: number };
}) {
  const { questionId } = params;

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

  return (
    <div id="questionPage">
      <BackToBankLink />
      <QuestionCard question={question} />
      <PracticeControls questionId={questionId} />
      {/* Step 4 迁移前：QuestionAiPanel + QuestionAiExplain 由悬浮球宿主接管，旧版面板隐藏 */}
      {/* <QuestionAiPanel questionId={questionId} /> */}
      {/* <QuestionAiExplain questionId={questionId} /> */}
    </div>
  );
}

"use client";

import { usePathname, useRouter } from "next/navigation";
import { useDispatch } from "react-redux";
import { message, Tag } from "antd";
import { QuestionCardAction, QuestionCardData } from "@/libs/agentStream";
import { closePanel } from "@/stores/aiHost";
import { addQuestionBankQuestionUsingPost } from "@/api/questionBankQuestionController";

/** 后端未下发 actions 时的兜底按钮 */
const DEFAULT_ACTIONS: QuestionCardAction[] = [
  { type: "view_bank", label: "查看题目" },
  { type: "add_bank", label: "加入题库" },
  { type: "solve", label: "去解答" },
];

/** 标签配色：按序号取色，保证同一卡片内颜色稳定且有区分度 */
const TAG_COLORS = ["blue", "green", "orange", "purple", "cyan", "magenta"];

/** 动作文案：以 type 为准，避免后端旧文案（查看题库）泄漏到前端 */
const ACTION_LABELS: Record<string, string> = {
  view_bank: "查看题目",
  add_bank: "加入题库",
  solve: "去解答",
};

/**
 * 结构化题目卡片（MessageType = QUESTION_CARD）
 * <p>
 * 数据完全来自后端 JSON（id/title/tags/summary/actions），前端不做文本正则解析。
 * 动作语义：
 * - view_bank（查看题目）：关闭悬浮窗 + SPA 跳转题目页，绝不触发 AI 对话
 * - add_bank（加入题库）：调用加入题库接口（无题库上下文时模拟成功），不跳转
 * - solve（去解答）：直接跳转题目页
 */
export default function QuestionCardMessage({ card }: { card: QuestionCardData }) {
  const router = useRouter();
  const pathname = usePathname();
  const dispatch = useDispatch();

  const target = card.url || `/question/${card.id}`;
  const actions = card.actions && card.actions.length > 0 ? card.actions : DEFAULT_ACTIONS;
  const tags = card.tags ?? [];

  // 当前是否处于题库上下文：/bank/{bankId}/question/{questionId}
  const bankMatch = pathname?.match(/^\/bank\/(\d+)\//);
  const bankId = bankMatch ? Number(bankMatch[1]) : undefined;

  const handleAction = async (action: QuestionCardAction) => {
    const url = action.url || target;

    // 加入题库：不跳转，直接调用接口（没有题库上下文时模拟成功）
    if (action.type === "add_bank") {
      if (!bankId) {
        message.success("已加入我的题库（模拟）");
        return;
      }
      try {
        await addQuestionBankQuestionUsingPost({ questionBankId: bankId, questionId: card.id });
        message.success("已加入题库");
      } catch (e: any) {
        message.error(e?.message || "加入题库失败");
      }
      return;
    }

    // 查看题目：先关闭悬浮窗，再跳转，不触发任何 AI 对话
    if (action.type === "view_bank") {
      dispatch(closePanel());
      router.push(url);
      return;
    }

    // 去解答：关闭悬浮窗后跳转，避免新页面继续停留在 AI 对话界面
    if (action.type === "solve") {
      dispatch(closePanel());
      router.push(url);
      return;
    }

    router.push(url);
  };

  return (
    <div className="ai-qcard">
      <div className="ai-qcard-head">
        <span className="ai-qcard-badge">同类题推荐</span>
      </div>

      <a
        className="ai-qcard-title"
        href={target}
        onClick={(e) => {
          e.preventDefault();
          router.push(target);
        }}
      >
        {card.title}
      </a>

      {tags.length > 0 && (
        <div className="ai-qcard-tags">
          {tags.map((tag, i) => (
            <Tag key={`${tag}-${i}`} color={TAG_COLORS[i % TAG_COLORS.length]} style={{ marginInlineEnd: 6 }}>
              {tag}
            </Tag>
          ))}
        </div>
      )}

      {card.summary && <p className="ai-qcard-summary">{card.summary}</p>}

      <div className="ai-qcard-actions">
        {actions.map((action, i) => (
          <button
            key={`${action.type}-${i}`}
            type="button"
            className={`ai-qcard-btn ${action.type === "solve" ? "is-primary" : ""}`}
            onClick={() => handleAction(action)}
          >
            {ACTION_LABELS[action.type] || action.label}
          </button>
        ))}
      </div>
    </div>
  );
}

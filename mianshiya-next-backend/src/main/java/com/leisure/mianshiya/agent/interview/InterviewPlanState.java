package com.leisure.mianshiya.agent.interview;

/**
 * 面试进行时状态：由「计划 + 已发生的用户回答数」纯函数推导。
 * <p>
 * 设计要点：面试进度不存任何可变状态字段——第几题、主回答轮还是追问轮，
 * 全部从会话里 USER 消息条数算出来。好处：
 * <ol>
 *   <li>状态机不会与消息流失步（崩溃 / 重启 / 重复请求都推不出矛盾状态）；</li>
 *   <li>幂等：同一会话任何时刻计算结果一致，前端轮询与后端装配 system prompt 用同一套推导。</li>
 * </ol>
 * 轮次约定（roundsPerQuestion=2）：第 1 次回答 = 该题主回答（面试官点评 + 追问），
 * 第 2 次回答 = 该题追问回答（面试官点评 + 进入下一题）。
 */
public class InterviewPlanState {

    public enum Phase {
        /** 还没有任何回答 */
        OPENING,
        /** 问答进行中 */
        QUESTIONING,
        /** 全部题目已答完，等待生成报告 */
        FINISHED
    }

    private final InterviewPlan plan;
    private final int userAnswers;

    private InterviewPlanState(InterviewPlan plan, int userAnswers) {
        this.plan = plan;
        this.userAnswers = Math.max(0, userAnswers);
    }

    public static InterviewPlanState derive(InterviewPlan plan, int userAnswers) {
        return new InterviewPlanState(plan, userAnswers);
    }

    /** 当前轮是第几次回答（1 起） */
    public int getAnswerOrdinal() {
        return userAnswers + 1;
    }

    /** 当前题目下标（0 起）。全部答完后停在最后一题。 */
    public int getQuestionIndex() {
        int count = plan.questionCount();
        if (count == 0) {
            return 0;
        }
        return Math.min(userAnswers / Math.max(1, plan.getRoundsPerQuestion()), count - 1);
    }

    /** 本轮在当前题内是主回答（0）还是追问回答（1） */
    public int getRoundInQuestion() {
        int rounds = Math.max(1, plan.getRoundsPerQuestion());
        return userAnswers % rounds;
    }

    public Phase getPhase() {
        if (userAnswers == 0) {
            return Phase.OPENING;
        }
        return userAnswers >= totalAnswers() ? Phase.FINISHED : Phase.QUESTIONING;
    }

    /** 全部题目需要的总回答次数 */
    public int totalAnswers() {
        return plan.questionCount() * Math.max(1, plan.getRoundsPerQuestion());
    }

    public boolean isAllAnswered() {
        return userAnswers >= totalAnswers();
    }

    public Long getCurrentQuestionId() {
        int count = plan.questionCount();
        if (count == 0) {
            return null;
        }
        return plan.getQuestionIds().get(getQuestionIndex());
    }

    public Long getNextQuestionId() {
        int next = getQuestionIndex() + 1;
        return next < plan.questionCount() ? plan.getQuestionIds().get(next) : null;
    }

    public InterviewPlan getPlan() {
        return plan;
    }

    public int getUserAnswers() {
        return userAnswers;
    }
}

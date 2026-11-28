package com.leisure.mianshiya.agent.practice;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 专项练习固定开场白。
 * <p>
 * 开场白不经过模型：建会话时直接落一条 assistant 消息，打开页面即可秒出，
 * 也不用每次为同一段模板付费。第一题写在开场白里，后续轮次由模型点评与追问。
 */
public final class PracticeOpening {

    private static final Map<String, String> FOCUS = new LinkedHashMap<>();
    private static final Map<String, String> FIRST_QUESTION = new LinkedHashMap<>();

    static {
        FOCUS.put("self-intro", "结构清晰度、与岗位的匹配度、亮点是否可验证");
        FOCUS.put("project", "业务理解、技术取舍、结果量化");
        FOCUS.put("salary", "底线管理、筹码表达、沟通分寸");
        FOCUS.put("personal", "稳定性、求职动机、职业规划清晰度");
        FOCUS.put("scenario", "问题定位、优先级判断、跨团队协作");
        FOCUS.put("analysis", "观点明确、论据充分、结论收束");
        FOCUS.put("impromptu", "表达结构、节奏控制、临场应变");

        FIRST_QUESTION.put("self-intro",
                "请用 90 秒以内做一个自我介绍。不要复述简历，讲一个能体现你核心特质的真实片段："
                        + "一次技术决策、一次协作冲突，或一次从 0 到 1 的落地。");
        FIRST_QUESTION.put("project",
                "挑一个你最有把握的项目，用 2 分钟讲清楚：业务目标、你的职责、关键技术选型，"
                        + "以及最终拿到的可量化结果。");
        FIRST_QUESTION.put("salary",
                "假设你当前月薪 20k，目标岗位预算 22k，而你的期望是 25k。"
                        + "请把你会对 HR 说的完整话术讲一遍。");
        FIRST_QUESTION.put("personal",
                "请用 1-2 分钟简单介绍你自己，重点说说你的稳定性、求职动机，"
                        + "以及为什么选择这个岗位。");
        FIRST_QUESTION.put("scenario",
                "你负责的线上接口突然大量超时，同事认为是数据库问题，你怀疑是缓存击穿。"
                        + "你会怎么排查并推进处理？");
        FIRST_QUESTION.put("analysis",
                "有人说「AI 会取代大部分初级程序员」，你怎么看？请给出观点、论据和结论。");
        FIRST_QUESTION.put("impromptu",
                "请以「我最想改变的一个工作习惯」为题，做一段 2 分钟的即兴演讲。");
    }

    private PracticeOpening() {
    }

    public static String of(String topicKey, String topicTitle) {
        String title = topicTitle == null || topicTitle.isEmpty() ? "综合" : topicTitle;
        String focus = FOCUS.getOrDefault(topicKey, "表达结构、内容细节与追问应对");
        String question = FIRST_QUESTION.getOrDefault(topicKey,
                "请先做一个 1-2 分钟的自我介绍，重点讲一个能体现你能力的真实片段。");
        return "你好，我是 AI 面试官「墨师」。本次专项练习聚焦**" + title + "**，重点考察：" + focus + "。\n\n"
                + "常见失分点通常有三类：一是回答空泛，只有态度没有事实；"
                + "二是前后信息不一致，经不起追问；三是只讲结果，不讲取舍和过程。\n\n"
                + "我们先从第一题开始：\n\n"
                + question;
    }
}

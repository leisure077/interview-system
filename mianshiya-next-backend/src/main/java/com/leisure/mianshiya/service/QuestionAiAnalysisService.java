package com.leisure.mianshiya.service;

import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.model.vo.QuestionAiAnalysisVO;

import java.util.function.Consumer;

/**
 * 题目 AI 讲解
 */
public interface QuestionAiAnalysisService {

    /**
     * 降级内容的 provider 标识：前端按它把「题库自带题解」和「模型输出」区分展示
     */
    String FALLBACK_PROVIDER = "fallback";

    /**
     * 读某道题的 AI 讲解：缓存 -> 数据库已生成的结果 -> 现场生成并落库。
     *
     * @param question 题目实体（题面与题解是生成输入）
     * @return 讲解视图
     */
    QuestionAiAnalysisVO getExplainVO(Question question);

    /**
     * 流式读讲解：每产出一段就回调一次 onChunk，返回时全部段落已经给完。
     * <p>
     * 只有「缓存和库里都没有」的那一次真的调模型；已生成的结果按同样的切块节奏回放，
     * 所以第二次及以后的访问不产生任何模型费用。
     *
     * @param question 题目实体
     * @param onChunk  段落回调，内容拼接起来与完整讲解逐字相同
     * @return 完整讲解视图，给收尾事件带上 provider、token 这类成本信息
     */
    QuestionAiAnalysisVO streamExplain(Question question, Consumer<String> onChunk);

    /**
     * 熔断降级用的静态题解：直接拿题库自带的参考答案和解析拼一份，不调模型、不占额度。
     * <p>
     * provider 标成 fallback 而不是伪装成模型输出，前端会把这个身份显示给用户。
     *
     * @param question 题目实体
     * @return 讲解视图
     */
    QuestionAiAnalysisVO buildStaticAnswer(Question question);

    /**
     * 题目内容变更后作废讲解：清缓存并删掉当前提示词版本已落库的那份，
     * 下次读时按新题面重新生成。旧版本的结果保留，用作成本追溯。
     *
     * @param questionId 题目 id
     */
    void invalidate(Long questionId);
}

package com.leisure.mianshiya.service;

import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.model.vo.QuestionAiAnalysisVO;

/**
 * 题目 AI 讲解
 */
public interface QuestionAiAnalysisService {

    /**
     * 读某道题的 AI 讲解：缓存 -> 数据库已生成的结果 -> 现场生成并落库。
     *
     * @param question 题目实体（题面与题解是生成输入）
     * @return 讲解视图
     */
    QuestionAiAnalysisVO getExplainVO(Question question);

    /**
     * 题目内容变更后作废讲解：清缓存并删掉当前提示词版本已落库的那份，
     * 下次读时按新题面重新生成。旧版本的结果保留，用作成本追溯。
     *
     * @param questionId 题目 id
     */
    void invalidate(Long questionId);
}

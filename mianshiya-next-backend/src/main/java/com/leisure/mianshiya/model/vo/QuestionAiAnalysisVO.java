package com.leisure.mianshiya.model.vo;

import com.leisure.mianshiya.model.entity.QuestionAiAnalysis;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;
import java.util.Date;

/**
 * 题目 AI 讲解视图
 */
@Data
public class QuestionAiAnalysisVO implements Serializable {

    /**
     * 题目 id
     */
    private Long questionId;

    /**
     * 提示词版本
     */
    private String promptVersion;

    /**
     * 生成方（mock / ark 等）
     */
    private String provider;

    /**
     * 模型编码
     */
    private String modelCode;

    /**
     * 讲解正文（Markdown）
     */
    private String content;

    /**
     * 输入 token 数（mock provider 为估算值）
     */
    private Integer inputTokens;

    /**
     * 输出 token 数（mock provider 为估算值）
     */
    private Integer outputTokens;

    /**
     * 生成耗时（毫秒）
     */
    private Long costMs;

    /**
     * 创建时间
     */
    private Date createTime;

    private static final long serialVersionUID = 1L;

    /**
     * 对象转 VO
     */
    public static QuestionAiAnalysisVO objToVo(QuestionAiAnalysis questionAiAnalysis) {
        if (questionAiAnalysis == null) {
            return null;
        }
        QuestionAiAnalysisVO vo = new QuestionAiAnalysisVO();
        BeanUtils.copyProperties(questionAiAnalysis, vo);
        return vo;
    }
}

package com.leisure.mianshiya.controller;

import com.leisure.mianshiya.common.BaseResponse;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.common.ResultUtils;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.model.vo.QuestionAiAnalysisVO;
import com.leisure.mianshiya.service.QuestionAiAnalysisService;
import com.leisure.mianshiya.service.QuestionService;
import com.leisure.mianshiya.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;

/**
 * 题目 AI 讲解接口
 */
@RestController
@RequestMapping("/question/ai")
@Slf4j
public class QuestionAiController {

    @Resource
    private QuestionService questionService;

    @Resource
    private QuestionAiAnalysisService questionAiAnalysisService;

    @Resource
    private UserService userService;

    /**
     * 获取某道题的 AI 讲解。
     * <p>
     * 要求登录：这是会消耗模型额度的能力，匿名可刷就等于让访问者花别人的钱。
     *
     * @param questionId 题目 id
     * @param request    请求（用于取登录用户）
     * @return 讲解内容与其成本信息
     */
    @GetMapping("/explain")
    public BaseResponse<QuestionAiAnalysisVO> getQuestionExplain(@RequestParam("questionId") long questionId,
                                                                HttpServletRequest request) {
        ThrowUtils.throwIf(questionId <= 0, ErrorCode.PARAMS_ERROR, "题目 id 不合法");
        // 未登录时 getLoginUser 直接抛 NOT_LOGIN_ERROR，这里要的是它的校验副作用
        userService.getLoginUser(request);
        Question question = questionService.getQuestionWithCache(questionId);
        ThrowUtils.throwIf(question == null, ErrorCode.NOT_FOUND_ERROR, "题目不存在");
        return ResultUtils.success(questionAiAnalysisService.getExplainVO(question));
    }
}

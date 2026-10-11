package com.leisure.mianshiya.controller;

import com.alibaba.fastjson.JSON;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 题目 AI 讲解接口
 */
@RestController
@RequestMapping("/question/ai")
@Slf4j
public class QuestionAiController {

    /**
     * 一次流式讲解的最长挂起时间。真实模型十几秒就该出完，超过这个时间说明上游卡死，
     * 让连接一直悬着只会占着线程和前端界面
     */
    private static final long STREAM_TIMEOUT_MILLIS = 60_000L;

    @Resource
    private QuestionService questionService;

    @Resource
    private QuestionAiAnalysisService questionAiAnalysisService;

    @Resource
    private UserService userService;

    @Resource
    @Qualifier("aiStreamExecutor")
    private ThreadPoolTaskExecutor aiStreamExecutor;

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

    /**
     * 流式获取 AI 讲解：正文按段推给前端，收尾事件带上 provider、token 这类成本信息。
     * <p>
     * 事件体是 JSON（{"delta":"..."}）而不是裸文本：Markdown 正文里全是换行，
     * SSE 的 data 字段遇到裸换行会被当成事件结束，剩下的半段就静默丢了。
     * <p>
     * 校验全部在返回 emitter 之前做完，失败仍走正常的 JSON 错误响应；
     * 一旦流开起来，HTTP 状态码就定死 200，前端只能靠事件判断失败，不好处理。
     *
     * @param questionId 题目 id
     * @param request    请求（用于取登录用户）
     * @return SSE 发射器
     */
    @GetMapping(value = "/explain/stream", produces = "text/event-stream;charset=UTF-8")
    public SseEmitter streamQuestionExplain(@RequestParam("questionId") long questionId, HttpServletRequest request) {
        ThrowUtils.throwIf(questionId <= 0, ErrorCode.PARAMS_ERROR, "题目 id 不合法");
        userService.getLoginUser(request);
        Question question = questionService.getQuestionWithCache(questionId);
        ThrowUtils.throwIf(question == null, ErrorCode.NOT_FOUND_ERROR, "题目不存在");

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
        // 前端断开后 send 会一直抛异常，标记一下就不再反复尝试；生成本身继续跑完，见服务层注释
        AtomicBoolean clientGone = new AtomicBoolean(false);
        aiStreamExecutor.execute(() -> {
            try {
                QuestionAiAnalysisVO vo = questionAiAnalysisService.streamExplain(question,
                        chunk -> sendQuietly(emitter, clientGone, "delta",
                                JSON.toJSONString(Collections.singletonMap("delta", chunk))));
                sendQuietly(emitter, clientGone, "done", JSON.toJSONString(vo));
                emitter.complete();
            } catch (Exception e) {
                log.warn("题目 {} 的 AI 讲解流式输出失败", questionId, e);
                // 事件名叫 failed 而不是 error：EventSource 原生就有一个 error 事件（连接断开、非 200），
                // 再占用这个名字，前端就没法区分「服务端告诉你生成失败」和「连接断了」
                sendQuietly(emitter, clientGone, "failed",
                        JSON.toJSONString(Collections.singletonMap("message", "讲解生成失败，请稍后重试")));
                emitter.complete();
            }
        });
        emitter.onTimeout(() -> emitter.complete());
        return emitter;
    }

    /**
     * 推一段就刷一次连接。失败多半是用户关了页面，只记一次标志位不再往上抛 ——
     * 抛出工作线程只会把整个生成打断，而额度已经花掉了。
     */
    private void sendQuietly(SseEmitter emitter, AtomicBoolean clientGone, String event, String jsonData) {
        if (clientGone.get()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name(event).data(jsonData));
        } catch (IOException | IllegalStateException e) {
            clientGone.set(true);
            log.info("AI 讲解流式连接已断开，停止推送：{}", e.getMessage());
        }
    }
}

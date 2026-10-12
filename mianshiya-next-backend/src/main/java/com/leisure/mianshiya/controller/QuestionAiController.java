package com.leisure.mianshiya.controller;

import com.alibaba.csp.sentinel.Entry;
import com.alibaba.csp.sentinel.EntryType;
import com.alibaba.csp.sentinel.SphU;
import com.alibaba.csp.sentinel.Tracer;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.fastjson.JSON;
import com.leisure.mianshiya.ai.AiStreamChunker;
import com.leisure.mianshiya.blackfilter.IpWhitelist;
import com.leisure.mianshiya.common.BaseResponse;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.common.ResultUtils;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.model.entity.User;
import com.leisure.mianshiya.model.vo.QuestionAiAnalysisVO;
import com.leisure.mianshiya.sentinel.SentinelConstant;
import com.leisure.mianshiya.service.QuestionAiAnalysisService;
import com.leisure.mianshiya.service.QuestionService;
import com.leisure.mianshiya.service.UserService;
import com.leisure.mianshiya.utils.ClientIpResolver;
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

    @Resource
    private IpWhitelist ipWhitelist;

    @Resource
    private ClientIpResolver clientIpResolver;

    /**
     * 获取某道题的 AI 讲解。
     * <p>
     * 要求登录：这是会消耗模型额度的能力，匿名可刷就等于让访问者花别人的钱。
     * <p>
     * 限流按登录用户而不是 IP（配额见 {@link SentinelConstant#questionAiExplain}），
     * 熔断时降级成题库自带的静态题解：既不占模型额度，也不让前端空手而归。
     * 命中缓存的读也要过一次计数，这是故意的 —— 想刷的人同样得先刷够配额，
     * 10 次/分钟对正常翻题的人够用，对脚本不够用。
     * <p>
     * WHITELIST_IPS 里的来源不参与这套计数，压测机/内部调用方才会被整体放行，
     * 和列表接口共用同一个开关，见 {@link IpWhitelist}。
     *
     * @param questionId 题目 id
     * @param request    请求（用于取登录用户）
     * @return 讲解内容与其成本信息
     */
    @GetMapping("/explain")
    public BaseResponse<QuestionAiAnalysisVO> getQuestionExplain(@RequestParam("questionId") long questionId,
                                                                HttpServletRequest request) {
        ThrowUtils.throwIf(questionId <= 0, ErrorCode.PARAMS_ERROR, "题目 id 不合法");
        User loginUser = userService.getLoginUser(request);
        Question question = questionService.getQuestionWithCache(questionId);
        ThrowUtils.throwIf(question == null, ErrorCode.NOT_FOUND_ERROR, "题目不存在");
        // 限流/熔断统计要包住真正的读+生成，慢调用比例才反映的是模型耗时而不是参数校验
        String userKey = String.valueOf(loginUser.getId());
        boolean guarded = isGuarded(request);
        Entry entry = null;
        try {
            if (guarded) {
                entry = SphU.entry(SentinelConstant.questionAiExplain, EntryType.IN, 1, userKey);
            }
            return ResultUtils.success(questionAiAnalysisService.getExplainVO(question));
        } catch (Throwable ex) {
            if (!BlockException.isBlockException(ex)) {
                // 业务异常上报给 Sentinel，累计到异常率熔断
                Tracer.trace(ex);
                log.error("获取题目 {} 的 AI 讲解失败", questionId, ex);
                return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "讲解生成失败，请稍后重试");
            }
            if (ex instanceof DegradeException) {
                return ResultUtils.success(questionAiAnalysisService.buildStaticAnswer(question));
            }
            return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "AI 讲解用得太频繁了，请稍后再试");
        } finally {
            if (entry != null) {
                entry.exit(1, userKey);
            }
        }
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
        User loginUser = userService.getLoginUser(request);
        Question question = questionService.getQuestionWithCache(questionId);
        ThrowUtils.throwIf(question == null, ErrorCode.NOT_FOUND_ERROR, "题目不存在");

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
        // 前端断开后 send 会一直抛异常，标记一下就不再反复尝试；生成本身继续跑完，见服务层注释
        AtomicBoolean clientGone = new AtomicBoolean(false);
        // 资源进出放在工作线程里包住真正的生成：慢调用统计量出来的才是模型耗时，
        // 而不是「把任务丢进线程池」的耗时。参数校验仍在返回 emitter 之前，失败走普通 JSON 错误响应
        String userKey = String.valueOf(loginUser.getId());
        // 来源 IP 必须在请求线程里解析：request 还回线程池就会被复用，工作线程再去读拿到的是别人的请求
        boolean guarded = isGuarded(request);
        aiStreamExecutor.execute(() -> {
            Entry entry = null;
            try {
                if (guarded) {
                    entry = SphU.entry(SentinelConstant.questionAiExplain, EntryType.IN, 1, userKey);
                }
                QuestionAiAnalysisVO vo = questionAiAnalysisService.streamExplain(question,
                        chunk -> sendQuietly(emitter, clientGone, "delta",
                                JSON.toJSONString(Collections.singletonMap("delta", chunk))));
                sendQuietly(emitter, clientGone, "done", JSON.toJSONString(vo));
                emitter.complete();
            } catch (Throwable ex) {
                if (!BlockException.isBlockException(ex)) {
                    Tracer.trace(ex);
                    log.warn("题目 {} 的 AI 讲解流式输出失败", questionId, ex);
                    // 事件名叫 failed 而不是 error：EventSource 原生就有一个 error 事件（连接断开、非 200），
                    // 再占用这个名字，前端就没法区分「服务端告诉你生成失败」和「连接断了」
                    sendQuietly(emitter, clientGone, "failed",
                            JSON.toJSONString(Collections.singletonMap("message", "讲解生成失败，请稍后重试")));
                } else if (ex instanceof DegradeException) {
                    // 熔断：降级内容和正常输出走同一套事件，前端不需要为降级再写一条渲染分支
                    streamStaticAnswer(question, emitter, clientGone);
                } else {
                    sendQuietly(emitter, clientGone, "failed",
                            JSON.toJSONString(Collections.singletonMap("message", "AI 讲解用得太频繁了，请稍后再试")));
                }
                emitter.complete();
            } finally {
                if (entry != null) {
                    entry.exit(1, userKey);
                }
            }
        });
        emitter.onTimeout(() -> emitter.complete());
        return emitter;
    }

    /**
     * 这个来源要不要计入 AI 讲解的限流与熔断统计。
     * <p>
     * 判断按来源 IP，配额按登录用户 —— 两者不冲突：白名单说的是「这台机器是我们自己人，
     * 别拿它做防刷」，用户配额说的是「一个人别把额度刷光」。压测机不放开的话，
     * 一轮压测测出来的全是自己限流器的拒绝数，和被测系统的容量无关。
     */
    private boolean isGuarded(HttpServletRequest request) {
        return !ipWhitelist.contains(clientIpResolver.resolve(request));
    }

    /**
     * 把题库自带的题解按流式推出去（熔断降级路径）
     */
    private void streamStaticAnswer(Question question, SseEmitter emitter, AtomicBoolean clientGone) {
        QuestionAiAnalysisVO vo = questionAiAnalysisService.buildStaticAnswer(question);
        AiStreamChunker.forEach(vo.getContent(), chunk -> sendQuietly(emitter, clientGone, "delta",
                JSON.toJSONString(Collections.singletonMap("delta", chunk))));
        sendQuietly(emitter, clientGone, "done", JSON.toJSONString(vo));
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

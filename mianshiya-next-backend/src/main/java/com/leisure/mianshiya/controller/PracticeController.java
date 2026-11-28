package com.leisure.mianshiya.controller;

import com.leisure.mianshiya.agent.AgentService;
import com.leisure.mianshiya.agent.AgentSession;
import com.leisure.mianshiya.agent.AgentSessionType;
import com.leisure.mianshiya.agent.practice.PracticeOpening;
import com.leisure.mianshiya.agent.practice.PracticePlan;
import com.leisure.mianshiya.common.BaseResponse;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.common.ResultUtils;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.model.entity.User;
import com.leisure.mianshiya.service.UserService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 专项练习：AI 面试官按主题带练 / 面试押题。
 * <p>
 * 只负责建会话与写计划；对话复用 {@code /agent/session/{id}/message} 的 SSE 通道，
 * 人设与考察框架由 {@code AgentPromptFactory#practicePrompt} 按 configJson 装配。
 * 主题白名单在服务端维护，客户端传的标题不采信，避免伪造任意提示词场景。
 */
@RestController
@RequestMapping("/practice")
public class PracticeController {

    /** 岗位 / 公司 / 岗位描述长度上限，防止超长输入挤爆上下文 */
    private static final int MAX_CONTEXT_LENGTH = 2000;

    /** 主题白名单：key 与前端约定一致，title 以快照写入 configJson */
    private static final Map<String, String> TOPICS = new LinkedHashMap<>();

    static {
        TOPICS.put("self-intro", "自我介绍");
        TOPICS.put("project", "项目介绍");
        TOPICS.put("salary", "薪资谈判");
        TOPICS.put("personal", "个人信息题");
        TOPICS.put("scenario", "情景题");
        TOPICS.put("analysis", "综合分析");
        TOPICS.put("impromptu", "即兴演讲");
    }

    @Resource
    private AgentService agentService;

    @Resource
    private UserService userService;

    @PostMapping("/start")
    public BaseResponse<Map<String, Object>> start(@RequestBody(required = false) Map<String, Object> body,
                                                   HttpServletRequest request) {
        User loginUser = userService.getLoginUser(request);
        ThrowUtils.throwIf(body == null, ErrorCode.PARAMS_ERROR, "请求参数为空");

        String mode = normalizeMode(body.get("mode"));
        Object contextValue = body.get("context");
        String context = contextValue == null ? null : StringUtils.trimToNull(String.valueOf(contextValue));
        ThrowUtils.throwIf(context != null && context.length() > MAX_CONTEXT_LENGTH,
                ErrorCode.PARAMS_ERROR, "岗位描述不能超过 " + MAX_CONTEXT_LENGTH + " 字");

        String topicKey;
        String topicTitle;
        if ("PREDICT".equals(mode)) {
            topicKey = "predict";
            topicTitle = "面试押题";
            ThrowUtils.throwIf(context == null, ErrorCode.PARAMS_ERROR,
                    "请先填写岗位名称 / 公司 / 岗位描述");
        } else {
            Object topicValue = body.get("topicKey");
            topicKey = topicValue == null ? null : StringUtils.trimToNull(String.valueOf(topicValue));
            ThrowUtils.throwIf(topicKey == null || !TOPICS.containsKey(topicKey),
                    ErrorCode.PARAMS_ERROR, "练习主题非法");
            topicTitle = TOPICS.get(topicKey);
        }

        PracticePlan plan = new PracticePlan();
        plan.setPracticeMode(mode);
        plan.setTopicKey(topicKey);
        plan.setTopicTitle(topicTitle);
        plan.setContext(context);

        AgentSession session = agentService.createSession(loginUser.getId(), AgentSessionType.PRACTICE,
                "专项练习 · " + topicTitle, null, 0);
        agentService.saveConfigJson(session.getId(), plan.toJson());
        if ("TOPIC".equals(mode)) {
            // 开场白固定落库，不调用模型：打开练习室秒出第一题，也省掉每次重复生成的费用
            agentService.appendAssistantMessage(session.getId(), PracticeOpening.of(topicKey, topicTitle));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", session.getId());
        result.put("mode", mode);
        result.put("topicKey", topicKey);
        result.put("topicTitle", topicTitle);
        return ResultUtils.success(result);
    }

    private static String normalizeMode(Object value) {
        String mode = StringUtils.trimToNull(String.valueOf(value == null ? "" : value));
        if (mode == null) {
            return "TOPIC";
        }
        mode = mode.toUpperCase();
        ThrowUtils.throwIf(!"TOPIC".equals(mode) && !"PREDICT".equals(mode),
                ErrorCode.PARAMS_ERROR, "练习模式非法");
        return mode;
    }
}

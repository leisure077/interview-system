package com.leisure.mianshiya.exception;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotRoleException;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.leisure.mianshiya.common.BaseResponse;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.common.ResultUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器
 * <p>
 * Sentinel 的两种异常：
 * <ul>
 *   <li>BlockException — 被限流/热点参数/黑白名单规则拦下，请求未进入业务逻辑；返回"当前人多"即可，别暴露内部细节</li>
 *   <li>DegradeException — 熔断降级中，资源按降级规则直接拒绝；和 BlockException 区分是为了前端能知道"系统恢复后再试" vs "真的有人在刷"</li>
 * </ul>
 * 注意：Controller 上 @SentinelResource 配置了 blockHandler 时，BlockException 不会冒泡到这里，
 * 直接走方法级 fallback（QuestionBankController 就是这种情况）。
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * 限流 / 热点参数拦截：请求被规则直接拒绝，业务逻辑根本没进
     */
    @ExceptionHandler(BlockException.class)
    public BaseResponse<?> sentinelBlockHandler(BlockException e) {
        log.warn("[Sentinel][Block] 资源被拦截 rule={}, resource={}, limitApp={}",
                e.getRule() != null ? e.getRule().getClass().getSimpleName() : "unknown",
                e.getRule() != null ? e.getRule().getResource() : "?",
                e.getRule() != null ? e.getRule().getLimitApp() : "?");
        return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "当前请求过于频繁，请稍后再试");
    }

    /**
     * 熔断降级：资源被慢调用比例/异常率判定熔断，触发降级
     */
    @ExceptionHandler(DegradeException.class)
    public BaseResponse<?> sentinelDegradeHandler(DegradeException e) {
        log.warn("[Sentinel][Degrade] 资源熔断降级 resource={}",
                e.getRule() != null ? e.getRule().getResource() : "?");
        return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "系统正在自我保护中，请稍后再试");
    }

    @ExceptionHandler(BusinessException.class)
    public BaseResponse<?> businessExceptionHandler(BusinessException e) {
        log.error("BusinessException", e);
        return ResultUtils.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(RuntimeException.class)
    public BaseResponse<?> runtimeExceptionHandler(RuntimeException e) {
        log.error("RuntimeException", e);
        return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "系统错误");
    }

    @ExceptionHandler(NotRoleException.class)
    public BaseResponse<?> notRoleExceptionHandler(RuntimeException e) {
        log.error("NotRoleException", e);
        return ResultUtils.error(ErrorCode.NO_AUTH_ERROR, "无权限");
    }

    @ExceptionHandler(NotLoginException.class)
    public BaseResponse<?> notLoginExceptionHandler(RuntimeException e) {
        log.error("NotLoginException", e);
        return ResultUtils.error(ErrorCode.NOT_LOGIN_ERROR, "未登录");
    }
}

package com.leisure.mianshiya.blackfilter;

import cn.hutool.json.JSONUtil;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.common.ResultUtils;
import com.leisure.mianshiya.utils.ClientIpResolver;

import javax.servlet.*;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 全局 IP 黑名单过滤，名单由配置动态下发（见 BlackIpUtils）
 */
public class BlackIpFilter implements Filter {

    private final ClientIpResolver clientIpResolver;

    public BlackIpFilter(ClientIpResolver clientIpResolver) {
        this.clientIpResolver = clientIpResolver;
    }

    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain) throws IOException, ServletException {
        String clientIp = clientIpResolver.resolve((HttpServletRequest) servletRequest);
        if (!BlackIpUtils.isBlackIp(clientIp)) {
            filterChain.doFilter(servletRequest, servletResponse);
            return;
        }
        HttpServletResponse httpResponse = (HttpServletResponse) servletResponse;
        // 用和其它接口同一套业务码，而不是自造 errorCode：前端和压测脚本都按 code 判定，
        // 不靠猜文本。被拒的请求没有业务语义，HTTP 状态直接给 403
        httpResponse.setStatus(HttpServletResponse.SC_FORBIDDEN);
        httpResponse.setContentType("application/json;charset=UTF-8");
        httpResponse.getWriter().write(JSONUtil.toJsonStr(
                ResultUtils.error(ErrorCode.FORBIDDEN_ERROR, "IP 在黑名单中，禁止访问")));
    }
}

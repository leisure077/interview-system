package com.leisure.mianshiya.blackfilter;

import com.leisure.mianshiya.utils.ClientIpResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 黑名单拦截：命中返回 403 + 业务码 40300，没命中原样放行。
 * <p>
 * 直接 new 过滤器，不加载 Spring 上下文（名单本身是静态工具类，注册方式不影响判定）。
 */
class BlackIpFilterTest {

    @AfterEach
    void clearBlackList() {
        BlackIpUtils.rebuildBlackIp(null);
    }

    private MockFilterChain doFilter(String peer, String xForwardedFor, ClientIpResolver resolver) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(peer);
        if (xForwardedFor != null) {
            request.addHeader("X-Forwarded-For", xForwardedFor);
        }
        MockFilterChain chain = new MockFilterChain();
        new BlackIpFilter(resolver).doFilter(request, new MockHttpServletResponse(), chain);
        return chain;
    }

    private MockHttpServletResponse filterResponse(String peer, ClientIpResolver resolver) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(peer);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new BlackIpFilter(resolver).doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void shouldPassThroughWhenNotListed() throws Exception {
        ClientIpResolver resolver = new ClientIpResolver();
        assertNotNull(doFilter("203.0.113.1", null, resolver).getRequest(), "没命中名单却被拦了");
    }

    @Test
    void shouldBlockListedIpWithBusinessCode() throws Exception {
        BlackIpUtils.rebuildBlackIp("blackIpList:\n  - 203.0.113.66\n");
        MockHttpServletResponse response = filterResponse("203.0.113.66", new ClientIpResolver());
        assertEquals(403, response.getStatus());
        // 统一成项目的 code 体系，不再是自造的 errorCode -1
        assertTrue(response.getContentAsString().contains("\"code\":40300"), response.getContentAsString());
    }

    @Test
    void spoofedHeaderShouldNotBypassBlock() throws Exception {
        BlackIpUtils.rebuildBlackIp("blackIpList:\n  - 203.0.113.66\n");
        // 被封的来源伪造 XFF 想冒充别人：对端不可信，头不采信，依然按对端拦截
        assertNull(doFilter("203.0.113.66", "8.8.8.8", new ClientIpResolver()).getRequest());
        // 名单里只有 8.8.8.8，被封的 IP 带上这个头也蹭不到放行
        BlackIpUtils.rebuildBlackIp("blackIpList:\n  - 8.8.8.8\n");
        assertNotNull(doFilter("203.0.113.66", "8.8.8.8", new ClientIpResolver()).getRequest());
        // 只有可信代理转发的链才采信：此时按链上代理实测到的来源拦截
        BlackIpUtils.rebuildBlackIp("blackIpList:\n  - 203.0.113.66\n");
        ClientIpResolver behindProxy = new ClientIpResolver();
        behindProxy.setTrustedProxies(Collections.singletonList("127.0.0.1"));
        assertNull(doFilter("127.0.0.1", "1.1.1.1, 203.0.113.66", behindProxy).getRequest());
    }
}

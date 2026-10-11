package com.leisure.mianshiya.blackfilter;

import com.leisure.mianshiya.utils.ClientIpResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 黑名单拦截：命中返回 403 + 业务码 40300，没命中原样放行。
 * <p>
 * 直接 new 过滤器和名单，不加载 Spring 上下文。
 */
class BlackIpFilterTest {

    private IpBlacklist blacklist;

    @BeforeEach
    void setUp() {
        blacklist = new IpBlacklist();
    }

    private MockFilterChain doFilter(String peer, String xForwardedFor, ClientIpResolver resolver) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(peer);
        if (xForwardedFor != null) {
            request.addHeader("X-Forwarded-For", xForwardedFor);
        }
        MockFilterChain chain = new MockFilterChain();
        new BlackIpFilter(resolver, blacklist).doFilter(request, new MockHttpServletResponse(), chain);
        return chain;
    }

    private MockHttpServletResponse filterResponse(String peer, ClientIpResolver resolver) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(peer);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new BlackIpFilter(resolver, blacklist).doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void shouldPassThroughWhenNotListed() throws Exception {
        blacklist.refresh(Collections.singletonList("203.0.113.66"), "test");
        assertNotNull(doFilter("203.0.113.1", null, new ClientIpResolver()).getRequest(), "没命中名单却被拦了");
    }

    @Test
    void shouldBlockListedIpWithBusinessCode() throws Exception {
        blacklist.refresh(Collections.singletonList("203.0.113.66"), "test");
        MockHttpServletResponse response = filterResponse("203.0.113.66", new ClientIpResolver());
        assertEquals(403, response.getStatus());
        // 统一成项目的 code 体系，不再是自造的 errorCode -1
        assertTrue(response.getContentAsString().contains("\"code\":40300"), response.getContentAsString());
    }

    @Test
    void spoofedHeaderShouldNotBypassBlock() throws Exception {
        blacklist.refresh(Collections.singletonList("203.0.113.66"), "test");
        // 被封的来源伪造 XFF 想冒充别人：对端不可信，头不采信，依然按对端拦截
        assertNull(doFilter("203.0.113.66", "8.8.8.8", new ClientIpResolver()).getRequest());
        // 名单里只有 8.8.8.8，被封的 IP 带上这个头也蹭不到放行
        blacklist.refresh(Collections.singletonList("8.8.8.8"), "test");
        assertNotNull(doFilter("203.0.113.66", "8.8.8.8", new ClientIpResolver()).getRequest());
        // 只有可信代理转发的链才采信：此时按代理实测到的来源（链尾）拦截
        blacklist.refresh(Arrays.asList("203.0.113.66"), "test");
        ClientIpResolver behindProxy = new ClientIpResolver();
        behindProxy.setTrustedProxies(Collections.singletonList("127.0.0.1"));
        assertNull(doFilter("127.0.0.1", "1.1.1.1, 203.0.113.66", behindProxy).getRequest());
    }
}

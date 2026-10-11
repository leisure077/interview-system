package com.leisure.mianshiya.utils;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 客户端 IP 识别的防伪造行为。
 * <p>
 * 不加载 Spring 上下文，直接给 resolver 塞配置，验证「请求头能不能被客户端牵着走」。
 */
class ClientIpResolverTest {

    private ClientIpResolver resolverWith(String... trustedProxies) {
        ClientIpResolver resolver = new ClientIpResolver();
        resolver.setTrustedProxies(Arrays.asList(trustedProxies));
        return resolver;
    }

    private MockHttpServletRequest request(String peer, String xForwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(peer);
        if (xForwardedFor != null) {
            request.addHeader("X-Forwarded-For", xForwardedFor);
        }
        return request;
    }

    @Test
    void shouldIgnoreForwardedHeaderFromUntrustedPeer() {
        // 直连来源不在可信代理里：请求头是客户端自己写的，伪装无效
        assertEquals("203.0.113.9",
                resolverWith("127.0.0.1").resolve(request("203.0.113.9", "8.8.8.8")));
        // 空列表（本机开发 / 容器直连）时任何请求头都不采信
        assertEquals("127.0.0.1",
                resolverWith().resolve(request("127.0.0.1", "1.1.1.1")));
    }

    @Test
    void shouldTakeLastAddressFromTrustedProxy() {
        // 客户端先伪造了 1.1.1.1，代理把自己实际看到的来源追加在末尾
        String xff = "1.1.1.1, unknown, 203.0.113.7";
        assertEquals("203.0.113.7",
                resolverWith("127.0.0.1").resolve(request("127.0.0.1", xff)));
    }

    @Test
    void shouldFallBackToPeerWhenHeaderIsGarbage() {
        assertEquals("127.0.0.1",
                resolverWith("127.0.0.1").resolve(request("127.0.0.1", "not-an-ip, ../../etc/passwd")));
        assertNull(ClientIpResolver.lastForwardedAddress("999.1.1.1"));
        assertNull(ClientIpResolver.lastForwardedAddress(null));
    }

    @Test
    void shouldAcceptIpv6ButRejectDirtyValues() {
        assertEquals("2001:db8::1", ClientIpResolver.lastForwardedAddress("2001:db8::1"));
        assertNull(ClientIpResolver.lastForwardedAddress("2001:db8::1; drop table"));
        assertNull(ClientIpResolver.lastForwardedAddress("1.2.3"));
        assertEquals("1.2.3.4", ClientIpResolver.lastForwardedAddress("1.2.3.4"));
    }
}

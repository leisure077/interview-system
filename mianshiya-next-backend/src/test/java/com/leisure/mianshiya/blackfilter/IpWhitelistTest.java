package com.leisure.mianshiya.blackfilter;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 白名单只做精确匹配：这里的每一次命中都是一次防护豁免，不能有任何「大概匹配」。
 */
class IpWhitelistTest {

    @Test
    void shouldMatchExactlyAndTrimInjectedList() {
        IpWhitelist whitelist = new IpWhitelist();
        whitelist.setIps(Arrays.asList("127.0.0.1", " 10.0.0.5 ", "", null));
        whitelist.loadLocalConfig();
        assertTrue(whitelist.contains("127.0.0.1"));
        assertTrue(whitelist.contains("10.0.0.5"), "配置里的空格没清掉，白名单会静默失效");
        assertFalse(whitelist.contains("127.0.0.2"));
        assertFalse(whitelist.contains("10.0.0.50"));
        assertFalse(whitelist.contains(null));
    }

    @Test
    void shouldMatchTheWholeAddressNotAPrefix() {
        IpWhitelist whitelist = new IpWhitelist();
        whitelist.setIps(Collections.singletonList("127.0.0.1"));
        whitelist.loadLocalConfig();
        // 前缀式匹配等于把 127.0.0.1x、127.0.0.100 全放进来
        assertFalse(whitelist.contains("127.0.0.1, 8.8.8.8"));
        assertFalse(whitelist.contains("8.8.8.8"));
    }

    @Test
    void shouldBeEmptyWhenConfigBlank() {
        IpWhitelist whitelist = new IpWhitelist();
        whitelist.setIps(Collections.singletonList(""));
        whitelist.loadLocalConfig();
        assertFalse(whitelist.contains("127.0.0.1"), "空配置等于全放行");
    }
}

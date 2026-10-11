package com.leisure.mianshiya.blackfilter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 名单本身的两个关键语义：布隆误判不会变成误封、移出名单一定生效。
 */
class IpBlacklistTest {

    @Test
    void shouldOnlyBlockExactAddresses() {
        IpBlacklist blacklist = new IpBlacklist();
        blacklist.refresh(Collections.singletonList("203.0.113.66"), "test");
        assertTrue(blacklist.contains("203.0.113.66"));
        assertFalse(blacklist.contains("203.0.113.67"));
        assertFalse(blacklist.contains(null));
    }

    @Test
    void bloomFalsePositiveShouldNotBlockRealUser() {
        // 把误判率放到最松，逼布隆大量误报，再靠精确集合把人放出去
        IpBlacklist blacklist = new IpBlacklist();
        blacklist.setBloomFpp(0.9);
        List<String> ips = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            ips.add("203.0.113." + i);
        }
        blacklist.refresh(ips, "test");

        int bloomHits = 0;
        int falseBlocks = 0;
        for (int i = 0; i < 2000; i++) {
            String candidate = "198.51.100." + i;
            if (blacklist.getBloomFilter().mightContain(candidate)) {
                bloomHits++;
            }
            if (blacklist.contains(candidate)) {
                falseBlocks++;
            }
        }
        // 只查布隆的话这里必然有一批命中；复核之后一个都不该拦
        assertTrue(bloomHits > 0, "布隆没有按预期误报，这个用例失去意义");
        assertEquals(0, falseBlocks, "误判没有被精确复核挡住，正常用户被误封");
    }

    @Test
    void shouldRebuildLargeListWithoutExploding() {
        // 模板里 hutool 的 BitMapBloomFilter 在 capacity=10000 就直接 OOM，
        // 一次配置下发就能把服务打挂；换成按条数反推的布隆后这个规模只占几十 KB
        IpBlacklist blacklist = new IpBlacklist();
        List<String> ips = new ArrayList<>();
        for (int i = 0; i < 50000; i++) {
            ips.add("10." + (i >> 16 & 255) + "." + (i >> 8 & 255) + "." + (i & 255));
        }
        blacklist.refresh(ips, "test");
        assertEquals(50000, blacklist.getAddresses().size());
        assertTrue(blacklist.contains("10.0.7.232"));
        assertFalse(blacklist.contains("10.1.7.232"));
    }

    @Test
    void shouldDropAddressAfterRebuildWithoutIt() {
        IpBlacklist blacklist = new IpBlacklist();
        blacklist.refresh(Collections.singletonList("203.0.113.66"), "test");
        assertTrue(blacklist.contains("203.0.113.66"));
        // 布隆不支持删除，只能整桶重建 —— 这一步不生效就意味着封了再也解不开
        blacklist.refresh(Collections.singletonList("198.51.100.7"), "test");
        assertFalse(blacklist.contains("203.0.113.66"));
        assertTrue(blacklist.contains("198.51.100.7"));
    }

    @Test
    void shouldParseNacosYamlAndKeepListWhenConfigAbsent() {
        IpBlacklist blacklist = new IpBlacklist();
        blacklist.refreshFromYaml("blackIpList:\n  - 203.0.113.66\n  - 198.51.100.7\n");
        assertTrue(blacklist.contains("203.0.113.66"));
        assertTrue(blacklist.contains("198.51.100.7"));

        // 没起来 / dataId 不存在时 getConfig 返回的就是 null，这时绝不能把名单抹掉
        blacklist.refreshFromYaml(null);
        blacklist.refreshFromYaml("   ");
        assertTrue(blacklist.contains("203.0.113.66"), "Nacos 不可用把兜底名单清空了");
        // 配置里没有黑名单字段（改别的配置项时容易顺手删掉）同样保留
        blacklist.refreshFromYaml("server:\n  port: 8101\n");
        assertTrue(blacklist.contains("198.51.100.7"), "无关配置覆盖掉了黑名单");
        // 推了份解析不出映射的东西也不能抛穿
        blacklist.refreshFromYaml("just-a-string");
        assertTrue(blacklist.contains("203.0.113.66"));
        // 只有显式写空数组才算有意清空
        blacklist.refreshFromYaml("blackIpList: []");
        assertFalse(blacklist.contains("203.0.113.66"));
    }
}

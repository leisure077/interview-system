package com.leisure.mianshiya.blackfilter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 布隆的两个可量化性质：成员一定判得到（无假阴性），非成员的误判率贴着目标值。
 * <p>
 * 哈希是确定的，所以这里的数字可复现；出问题就是算法本身错了。
 */
class IpBloomFilterTest {

    @Test
    void shouldNeverMissAMemberAndKeepMeasuredFppNearTarget() {
        int entries = 1000;
        List<String> members = new ArrayList<>(entries);
        for (int i = 0; i < entries; i++) {
            members.add("203.0.113." + i);
        }
        IpBloomFilter filter = new IpBloomFilter(entries, 0.03);
        for (String member : members) {
            filter.add(member);
        }
        for (String member : members) {
            assertTrue(filter.mightContain(member), "布隆出现假阴性，名单里的人会漏放");
        }

        int probes = 50000;
        int falsePositive = 0;
        for (int i = 0; i < probes; i++) {
            // 3 段 4 组，结构上不会和 203.0.113.x 撞上
            if (filter.mightContain("198.51.100." + (i % 251) + "." + (i / 251))) {
                falsePositive++;
            }
        }
        // 理论 3%，放宽到 6% 只为挡住偶发的哈希聚簇，真写坏了算法是拦不住的
        assertTrue(falsePositive < probes * 0.06,
                "误判率 " + (falsePositive * 100.0 / probes) + "%，远超目标 3%");
    }

    @Test
    void shouldSizeBitsFromEntryCountNotFromAFixedCapacity() {
        IpBloomFilter filter = new IpBloomFilter(50000, 0.03);
        // m = -n·ln(p)/(ln2)² ≈ 36.5 万 bit ≈ 45KB，hutool 同规模要按 capacity 吃掉几个 G
        assertTrue(filter.bitCount() < 50000 * 12, "bit 数放大得不合理：" + filter.bitCount());
        assertEquals(5, filter.hashCount(), "k = m/n·ln2，50000 条 3% 应该是 5 个哈希");
    }
}

package com.leisure.mianshiya.blackfilter;

import java.util.BitSet;

/**
 * 只读布隆过滤器：只能回答「一定不在」和「可能在内」，删除靠整桶重建。
 * <p>
 * bit 数和哈希个数由预期条目数 n 与目标误判率 p 反推
 * （m = -n·ln(p) / (ln2)²，k = m/n·ln2），重建时传的是名单真实条数，
 * 所以不会出现「容量写小了 → 误判率失控」。
 */
final class IpBloomFilter {

    private static final long FNV_OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001B3L;
    private static final long GOLDEN_RATIO_SALT = 0x9E3779B97F4A7C15L;

    private final BitSet bitSet;
    private final int bitCount;
    private final int hashCount;

    IpBloomFilter(int expectedEntries, double falsePositiveProbability) {
        int n = Math.max(1, expectedEntries);
        double p = Math.min(0.9, Math.max(0.000001d, falsePositiveProbability));
        this.bitCount = Math.max(64, (int) Math.ceil(-n * Math.log(p) / (Math.log(2) * Math.log(2))));
        this.hashCount = Math.max(1, Math.min(16, (int) Math.round((double) bitCount / n * Math.log(2))));
        this.bitSet = new BitSet(bitCount);
    }

    void add(String value) {
        long firstHash = hash(value, FNV_OFFSET_BASIS);
        long stepHash = oddStep(value);
        for (int i = 0; i < hashCount; i++) {
            bitSet.set(index(firstHash + i * stepHash));
        }
    }

    boolean mightContain(String value) {
        long firstHash = hash(value, FNV_OFFSET_BASIS);
        long stepHash = oddStep(value);
        for (int i = 0; i < hashCount; i++) {
            if (!bitSet.get(index(firstHash + i * stepHash))) {
                return false;
            }
        }
        return true;
    }

    int bitCount() {
        return bitCount;
    }

    int hashCount() {
        return hashCount;
    }

    /**
     * 步长取奇数：m 为 2 的幂时 gcd(step, m)=1，k 个下标必然互不相同，
     * 否则偶数步长会让多个哈希落到同几个 bit 上，误判率明显高于理论值
     */
    private long oddStep(String value) {
        return hash(value, GOLDEN_RATIO_SALT) | 1L;
    }

    /**
     * 两次 FNV-1a 取不同种子，再用 Kirsch-Mitzenmacher 的 h1 + i·h2 造出 k 个下标
     */
    private static long hash(String value, long seed) {
        long h = seed;
        for (int i = 0; i < value.length(); i++) {
            h = (h ^ value.charAt(i)) * FNV_PRIME;
        }
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        return h ^ (h >>> 29);
    }

    private int index(long hash) {
        return (int) Math.floorMod(hash, (long) bitCount);
    }
}

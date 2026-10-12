package com.leisure.mianshiya.utils;

import org.junit.jupiter.api.Test;
import org.springframework.util.DigestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 密码散列的三条契约：新密码走 BCrypt（随机盐、可校验）、存量 MD5 仍能登录并被判为需迁移、
 * 非法密文不能把校验流程带崩。纯函数，不依赖任何中间件，适合放 CI。
 */
class PasswordUtilsTest {

    // 存量格式：MD5("leisure" + "12345678")，即品牌改名后代码里那套全局盐 MD5 的产物
    private static final String LEGACY_HASH_OF_12345678 = "e02b997f09a143cbc9d500d5a8a18b40";

    @Test
    void hashShouldProduceVerifiableBcryptWithRandomSalt() {
        String raw = "12345678";
        String hash = PasswordUtils.hash(raw);

        assertTrue(hash.startsWith("$2"), "新密码必须是 BCrypt 密文");
        assertTrue(PasswordUtils.matches(raw, hash), "正确密码应校验通过");
        assertFalse(PasswordUtils.matches("wrong-password", hash), "错误密码不应通过");

        // BCrypt 每次加随机盐：同一明文两次结果不同，但都能校验回原文
        String anotherHash = PasswordUtils.hash(raw);
        assertNotEquals(hash, anotherHash, "相同明文的两次散列应因随机盐而不同");
        assertTrue(PasswordUtils.matches(raw, anotherHash));
    }

    @Test
    void legacyMd5ShouldStillMatchAndBeFlaggedForUpgrade() {
        // 重算一遍钉死全局盐就是 "leisure"，防止有人改了盐却没同步种子数据
        assertEquals(DigestUtils.md5DigestAsHex(("leisure" + "12345678").getBytes()),
                LEGACY_HASH_OF_12345678);

        assertTrue(PasswordUtils.matches("12345678", LEGACY_HASH_OF_12345678),
                "存量 MD5 用户必须还能登录，否则迁移无从谈起");
        assertFalse(PasswordUtils.matches("12345679", LEGACY_HASH_OF_12345678));
        assertTrue(PasswordUtils.needsUpgrade(LEGACY_HASH_OF_12345678),
                "非 BCrypt 密文应被判为需要迁移");
    }

    @Test
    void bcryptShouldNotBeFlaggedForUpgrade() {
        String hash = PasswordUtils.hash("12345678");
        assertFalse(PasswordUtils.needsUpgrade(hash), "已是 BCrypt 的无需再迁移");
    }

    @Test
    void malformedOrBlankStoredHashShouldFailSafely() {
        // 库里存了形似 BCrypt 但内容非法的串，checkpw 会抛异常，必须被吞成 false 而不是 500
        assertFalse(PasswordUtils.matches("12345678", "$2a$10$not-a-real-hash"));
        assertFalse(PasswordUtils.matches("12345678", ""));
        assertFalse(PasswordUtils.matches("12345678", null));
        assertFalse(PasswordUtils.matches(null, LEGACY_HASH_OF_12345678));
        assertFalse(PasswordUtils.needsUpgrade(""));
        assertFalse(PasswordUtils.needsUpgrade(null));
    }
}

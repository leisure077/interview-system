package com.leisure.mianshiya.utils;

import cn.hutool.crypto.digest.BCrypt;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.DigestUtils;

/**
 * 密码散列：新密码一律 BCrypt（随机盐内嵌在密文里），
 * 存量的 MD5(全局盐+明文) 只在登录时参与校验，校验通过即由调用方升级为 BCrypt。
 */
public final class PasswordUtils {

    /** 历史版本的全局盐，仅用于校验存量 MD5 密文 */
    private static final String LEGACY_SALT = "leisure";

    private PasswordUtils() {
    }

    public static String hash(String rawPassword) {
        return BCrypt.hashpw(rawPassword, BCrypt.gensalt());
    }

    public static boolean matches(String rawPassword, String storedPassword) {
        if (StringUtils.isBlank(rawPassword) || StringUtils.isBlank(storedPassword)) {
            return false;
        }
        if (isBcrypt(storedPassword)) {
            try {
                return BCrypt.checkpw(rawPassword, storedPassword);
            } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                // 库里存的串形似 BCrypt 但不是合法密文：版本串太短会抛越界，格式错会抛非法参数，一律按校验失败处理
                return false;
            }
        }
        return legacyMd5(rawPassword).equals(storedPassword);
    }

    /** 存量 MD5 密文需要迁移；BCrypt 密文不需要 */
    public static boolean needsUpgrade(String storedPassword) {
        return StringUtils.isNotBlank(storedPassword) && !isBcrypt(storedPassword);
    }

    private static boolean isBcrypt(String storedPassword) {
        return storedPassword.startsWith("$2");
    }

    private static String legacyMd5(String rawPassword) {
        return DigestUtils.md5DigestAsHex((LEGACY_SALT + rawPassword).getBytes());
    }
}

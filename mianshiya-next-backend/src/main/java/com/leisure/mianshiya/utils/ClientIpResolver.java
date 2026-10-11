package com.leisure.mianshiya.utils;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;

/**
 * 客户端 IP 识别。
 * <p>
 * 「读 X-Forwarded-For 的第一段」在这套代码里等于没有防护：这个头是请求方自己写的，
 * 被拉黑的客户端加一行头就能伪装成任意 IP，黑名单和按 IP 的热点参数限流会同时失效。
 * 这里只在<b>直连对端确实是可信代理</b>时才采信该头，并且取<b>最后一段</b> ——
 * Nginx 的 proxy_add_x_forwarded_for 是把它实际看到的连接来源追加在末尾，
 * 前面的段落都可能由客户端伪造，最后一段伪造不了。
 */
@Data
@Component
@ConfigurationProperties(prefix = "mianshiya.client-ip")
public class ClientIpResolver {

    /**
     * 可信代理的对端地址。直接对外提供服务（本机开发、容器直连）时留空，此时一律用对端地址；
     * 同机 Nginx 反代时填 [127.0.0.1]。IPv6 对端按文本精确匹配，不做规范化。
     */
    private List<String> trustedProxies = new ArrayList<>();

    public String resolve(HttpServletRequest request) {
        String peer = request.getRemoteAddr();
        if (!trustedProxies.contains(peer)) {
            return peer;
        }
        String forwarded = lastForwardedAddress(request.getHeader("X-Forwarded-For"));
        return forwarded == null ? peer : forwarded;
    }

    /**
     * 从后往前找第一个合法的 IP，整串都不合法时返回 null（宁可退回对端地址，也不要拿脏值当 key）
     */
    static String lastForwardedAddress(String xForwardedFor) {
        if (xForwardedFor == null || xForwardedFor.isEmpty()) {
            return null;
        }
        String[] chain = xForwardedFor.split(",");
        for (int i = chain.length - 1; i >= 0; i--) {
            String candidate = chain[i].trim();
            if (isIp(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    static boolean isIp(String value) {
        if (value == null || value.isEmpty() || "unknown".equalsIgnoreCase(value)) {
            return false;
        }
        if (value.indexOf(':') >= 0) {
            // IPv6 不在此展开校验，只挡字符集，避免把任意文本写进名单 key
            return value.matches("[0-9a-fA-F:]+");
        }
        String[] groups = value.split("\\.", -1);
        if (groups.length != 4) {
            return false;
        }
        for (String group : groups) {
            if (group.isEmpty() || group.length() > 3) {
                return false;
            }
            for (int i = 0; i < group.length(); i++) {
                if (!Character.isDigit(group.charAt(i))) {
                    return false;
                }
            }
            if (Integer.parseInt(group) > 255) {
                return false;
            }
        }
        return true;
    }
}

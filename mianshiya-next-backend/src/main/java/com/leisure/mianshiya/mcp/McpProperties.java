package com.leisure.mianshiya.mcp;

import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * MCP 端点配置，前缀 mcp。
 * <p>
 * 外部客户端（无站内 cookie 的 Agent）用 {@code Authorization: Bearer <key>} 接入，
 * key 白名单在这里配置；命中后以 {@code api-key-default-user-id} 作为工具执行用户。
 * 默认值仅用于本地联调，生产必须通过环境变量 / Nacos 覆盖。
 */
@Data
@Component
@ConfigurationProperties(prefix = "mcp")
public class McpProperties {

    /**
     * API Key 白名单，逗号分隔
     */
    private String apiKeys = "";

    /**
     * 使用 API Key 接入时，工具操作归属的站内用户 id
     */
    private Long apiKeyDefaultUserId = 1L;

    public boolean isApiKeyAllowed(String key) {
        if (StringUtils.isBlank(key) || StringUtils.isBlank(apiKeys)) {
            return false;
        }
        for (String item : apiKeys.split(",")) {
            if (key.equals(item.trim())) {
                return true;
            }
        }
        return false;
    }
}

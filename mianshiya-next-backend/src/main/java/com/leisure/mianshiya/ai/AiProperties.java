package com.leisure.mianshiya.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 讲解相关配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "mianshiya.ai")
public class AiProperties {

    /**
     * 生成方：mock 走本地模板、不调任何外部服务；真实 provider（按量付费）后接。
     * <p>
     * 和 IP 黑名单启停同一个思路：用配置切，不靠注释 @Component，这样同一个产物能区分环境。
     */
    private String provider = "mock";

    /**
     * 提示词版本。改提示词就是换了一份结果，所以版本号既进缓存 key 也进数据库唯一键，
     * 版本一换旧结果整体失去引用，不需要精确删除。
     */
    private String promptVersion = "v1";

    /**
     * 讲解的 L2 过期秒数。同一版提示词下结果是静态的，TTL 只兜「题目被改但没触发失效」的意外。
     */
    private long explainCacheTtlSeconds = 6 * 60 * 60L;
}

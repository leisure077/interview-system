package com.leisure.mianshiya.blackfilter;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 可信来源白名单：命中即整个来源不参与 Sentinel 的限流与熔断统计。
 * <p>
 * 存在的理由是压测：列表接口按 IP 每分钟 60 次、AI 讲解按登录用户每分钟 10 次，
 * 压测机从一个地址打过来，绝大多数请求会被自己的限流拒掉，测出来的吞吐和被测系统的容量无关。
 * <p>
 * 放松的是「计数」而不是「热点参数是什么」：列表接口按 IP 计数、AI 讲解按用户 id 计数，
 * 白名单只看来源地址，命中就整体跳过 SphU.entry。
 * <p>
 * 两条边界：
 * 1) 白名单不放松黑名单 —— 同一个地址既在白名单又在黑名单时仍然 403，封禁优先；
 * 2) 不进配置中心 —— 名单里每个地址都是一次防护豁免，改它应该走发版而不是下发配置，
 *    也不接受布隆前置：这里要的是「一个都不能漏放」，快速判断换来的是误放风险，不划算。
 */
@Slf4j
@Data
@Component
@ConfigurationProperties(prefix = "mianshiya.whitelist")
public class IpWhitelist {

    /**
     * 逗号分隔注入：WHITELIST_IPS=127.0.0.1,10.0.0.5
     */
    private List<String> ips = Collections.emptyList();

    private volatile Set<String> addresses = Collections.emptySet();

    @PostConstruct
    public void loadLocalConfig() {
        if (CollUtil.isEmpty(ips)) {
            addresses = Collections.emptySet();
            return;
        }
        Set<String> next = new HashSet<>();
        for (String ip : ips) {
            if (StrUtil.isNotBlank(ip)) {
                next.add(ip.trim());
            }
        }
        addresses = next;
        if (!next.isEmpty()) {
            log.info("可信来源白名单已加载：{}（跳过热点参数限流，不影响黑名单封禁）", next);
        }
    }

    public boolean contains(String ip) {
        return ip != null && addresses.contains(ip);
    }
}

package com.leisure.mianshiya.blackfilter;

import com.alibaba.nacos.api.annotation.NacosInjected;
import com.alibaba.nacos.api.config.ConfigService;
import com.alibaba.nacos.api.config.listener.Listener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;

/**
 * 订阅 Nacos 的黑名单配置变更，把新的 blackIpList 推给 {@link IpBlacklist}。
 * <p>
 * 装配条件是 mianshiya.blacklist.nacos-enabled=true，而不是原来的「启用前把 @Component 注释打开」：
 * 靠改代码开关，同一个产物没法区分环境，还容易把注释漏在仓库里。
 * 关闭时应用照常用本地兜底名单启动，Nacos 挂了或没部署都不影响进程。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "mianshiya.blacklist", name = "nacos-enabled", havingValue = "true")
public class NacosListener implements InitializingBean {

    @NacosInjected
    private ConfigService configService;

    @Value("${nacos.config.data-id}")
    private String dataId;

    @Value("${nacos.config.group}")
    private String group;

    private final IpBlacklist ipBlacklist;

    public NacosListener(IpBlacklist ipBlacklist) {
        this.ipBlacklist = ipBlacklist;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        // 首次拉取 + 注册监听是一步完成的，避免「拉到旧值」和「订阅前恰好变更」之间的窗口
        // 注意 addCacheIfAbsent 在取配置之前，所以即使这里抛异常，订阅也已经挂上了
        try {
            String config = configService.getConfigAndSignListener(dataId, group, 3000L, new Listener() {
                @Override
                public Executor getExecutor() {
                    // 重建只是替换两个引用，交给 Nacos 的回调线程即可
                    return null;
                }

                @Override
                public void receiveConfigInfo(String configInfo) {
                    log.info("监听到黑名单配置变化：{}", configInfo);
                    ipBlacklist.refreshFromYaml(configInfo);
                }
            });
            ipBlacklist.refreshFromYaml(config);
            log.info("Nacos 黑名单监听已启动：dataId={}, group={}", dataId, group);
        } catch (Exception e) {
            // 启动这一刻 Nacos 不可达不能让进程起不来：黑名单只是防线之一，
            // 沿用本地兜底名单继续服务，等 Nacos 恢复后的推送即可
            log.error("Nacos 首次拉取黑名单失败，沿用本地兜底名单启动：dataId={}, group={}", dataId, group, e);
        }
    }
}

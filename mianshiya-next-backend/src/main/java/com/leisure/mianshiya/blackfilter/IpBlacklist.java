package com.leisure.mianshiya.blackfilter;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import javax.annotation.PostConstruct;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * IP 黑名单。
 * <p>
 * 布隆过滤器只当第一层「一定不在就直接放行」，命中「可能存在」后再用精确集合复核 ——
 * 单靠布隆会把正常用户误封（它有误判率），而它又不支持删除，所以移出名单只能整桶重建。
 * 每次重建换一对新的 (布隆, 集合) 引用，读侧看到的始终是成对的快照。
 * <p>
 * 没有用 hutool 的 BitMapBloomFilter：实测它的 capacity 每 1 个单位约分配 1MB 堆，
 * 4000 就 OOM，模板里默认的 958506 直接抛 NegativeArraySizeException ——
 * 也就是「往配置中心下发一份名单」就能把服务打挂，属于一次配置变更引发故障。
 */
@Slf4j
@Data
@Component
@ConfigurationProperties(prefix = "mianshiya.blacklist")
public class IpBlacklist {

    /**
     * 没有接 Nacos 时的兜底名单，本地和单机部署直接配这里
     */
    private List<String> ips = Collections.emptyList();

    /**
     * 目标误判率。因为命中后还有精确集合复核，误判只会多查一次集合，不会误封，
     * 所以这里可以放心用较宽松的值换小内存
     */
    private double bloomFpp = 0.03;

    private volatile IpBloomFilter bloomFilter = new IpBloomFilter(1, 0.03);

    private volatile Set<String> addresses = Collections.emptySet();

    @PostConstruct
    public void loadLocalConfig() {
        refresh(ips, "本地配置");
    }

    public boolean contains(String ip) {
        if (ip == null) {
            return false;
        }
        // 布隆说没有，就一定没有
        if (!bloomFilter.mightContain(ip)) {
            return false;
        }
        // 「可能有」必须复核，否则误判就成了误封
        return addresses.contains(ip);
    }

    /**
     * Nacos 下发的是整份 yaml，取 blackIpList 字段后整桶重建。
     * <p>
     * 「没拿到配置」和「拿到一份不含黑名单字段的配置」都不能当成清空：
     * Nacos 没起来或 dataId 不存在时，getConfig 返回的就是 null，
     * 这时如果整桶重建，兜底名单会被一份空配置抹掉，等于把所有被封的人当场放出来。
     * 只有显式写了 {@code blackIpList: []} 才算有意清空。
     */
    public void refreshFromYaml(String configInfo) {
        if (StrUtil.isBlank(configInfo)) {
            log.warn("没有从 Nacos 取到配置（服务未启动或 dataId 不存在），保留当前 {} 条名单", addresses.size());
            return;
        }
        Map<String, Object> config;
        try {
            config = new Yaml().loadAs(configInfo, Map.class);
        } catch (Exception e) {
            // 推了一份不是 yaml 映射的东西（比如手写了一行文本）：不能让异常吃掉现有名单
            log.error("Nacos 配置解析失败，保留当前 {} 条名单", addresses.size(), e);
            return;
        }
        if (!config.containsKey("blackIpList")) {
            log.warn("Nacos 配置里没有 blackIpList 字段，保留当前 {} 条名单；要清空请写 blackIpList: []", addresses.size());
            return;
        }
        @SuppressWarnings("unchecked")
        List<String> blackIpList = (List<String>) config.get("blackIpList");
        refresh(blackIpList, "Nacos 下发");
    }

    public synchronized void refresh(List<String> blackIpList, String source) {
        Set<String> nextAddresses = new HashSet<>();
        if (CollUtil.isNotEmpty(blackIpList)) {
            for (String ip : blackIpList) {
                if (StrUtil.isNotBlank(ip)) {
                    nextAddresses.add(ip.trim());
                }
            }
        }
        // 按真实条数建布隆，容量永远不会比名单小
        IpBloomFilter nextFilter = new IpBloomFilter(nextAddresses.size(), bloomFpp);
        for (String address : nextAddresses) {
            nextFilter.add(address);
        }
        bloomFilter = nextFilter;
        addresses = nextAddresses;
        log.info("IP 黑名单重建完成：{} 条，布隆 {} bit / {} 个哈希（来源：{}）",
                nextAddresses.size(), nextFilter.bitCount(), nextFilter.hashCount(), source);
    }
}

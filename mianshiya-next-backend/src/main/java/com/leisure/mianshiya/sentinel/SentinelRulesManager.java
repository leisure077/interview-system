package com.leisure.mianshiya.sentinel;

import cn.hutool.core.io.FileUtil;
import com.alibaba.csp.sentinel.datasource.*;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.degrade.circuitbreaker.CircuitBreakerStrategy;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import com.alibaba.csp.sentinel.transport.util.WritableDataSourceRegistry;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.TypeReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Sentinel 限流熔断规则管理器
 *
 *
 */
@Slf4j
@Component
public class SentinelRulesManager {

    /**
     * 规则文件目录（与运行目录同级），便于运维直接改文件热生效
     */
    private final File ruleDir = new File(System.getProperty("user.dir"), "sentinel");

    /**
     * Sentinel 规则热加载初始化 + Windows 权限修复。
     * <p>
     * 1. System.setProperty("csp.sentinel.log.dir", ...) 必须在任何 Sentinel 核心类被加载之前执行——
     *    Sentinel 内部的 LogWriter 在类加载时就会创建 .lck 锁文件，一旦目录已初始化再改属性就晚了。
     *    这里作为 @PostConstruct 执行，Spring 上下文初始化阶段触发，此时类加载顺序可控。
     * 2. seedRuleFiles / listenRules 失败都只影响规则热生效，不阻断主业务启动。
     */
    @PostConstruct
    public void initRules() {
        try {
            // --- 先解决 Windows 沙箱 .lck 权限问题 ---
            String sentinelLogDir = System.getProperty("csp.sentinel.log.dir");
            if (sentinelLogDir == null || sentinelLogDir.isEmpty()) {
                // 把 Sentinel 日志目录从默认的 ~/.logs/csp/ 重定向到项目内，避免沙箱拦截
                String projectLogDir = new File(System.getProperty("user.dir"), "logs" + File.separator + "sentinel").getAbsolutePath();
                FileUtil.mkdir(projectLogDir);
                System.setProperty("csp.sentinel.log.dir", projectLogDir);
                log.info("[Sentinel] 日志目录重定向到: {}", projectLogDir);
            }
            // 有些版本还需要这个属性控制日志输出
            System.setProperty("csp.sentinel.log.output.dir",
                    System.getProperty("csp.sentinel.log.dir"));

            seedRuleFiles();
            listenRules();
            log.info("[Sentinel] 规则热加载初始化完成");
        } catch (Exception e) {
            // Sentinel 日志目录权限问题（Windows 上 .lck 文件 AccessDenied）、或规则数据源初始化失败
            // 都只影响限流熔断规则的热生效，不阻断主业务启动
            log.warn("[Sentinel] 规则热加载初始化失败，降级为无热生效模式: {}", e.getMessage());
        }
    }

    /**
     * 首次启动写入默认规则文件。
     * <p>
     * 必须在注册文件数据源之前落盘：数据源注册时会立刻用文件内容覆盖内存规则，
     * 文件不存在就等于把刚加载的规则清空。已存在的文件不覆盖，保留 Dashboard 上调整过的规则。
     */
    private void seedRuleFiles() {
        FileUtil.mkdir(ruleDir);
        writeIfAbsent(paramFlowRulePath(), defaultParamFlowRules());
        writeIfAbsent(degradeRulePath(), defaultDegradeRules());
        writeIfAbsent(flowRulePath(), Collections.emptyList());
    }

    private <T> void writeIfAbsent(String path, List<T> defaultRules) {
        File file = new File(path);
        if (FileUtil.exist(file) && FileUtil.readUtf8String(file).trim().startsWith("[")) {
            return;
        }
        FileUtil.writeUtf8String(encodeJson(defaultRules), file);
        log.info("Sentinel 规则文件缺失或为空，写入默认规则：{}", path);
    }
    /**
     * 默认热点参数限流规则：
     * <ul>
     *   <li>题目列表：单 IP 每分钟最多 60 次；</li>
     *   <li>AI 讲解：单登录用户每分钟最多 10 次。这里不按 IP 是因为一次生成要占模型额度，
     *       而同一出口 NAT 后面可能站着几十个人，单 IP 配额要么松到挡不住刷子，要么紧到误伤正常人。</li>
     * </ul>
     */
    private List<ParamFlowRule> defaultParamFlowRules() {
        ParamFlowRule listRule = new ParamFlowRule(SentinelConstant.listQuestionVOByPage)
                .setParamIdx(0) // 对第 0 个附加参数限流，即 IP 地址
                .setCount(60) // 每分钟最多 60 次
                .setDurationInSec(60); // 规则的统计周期为 60 秒

        ParamFlowRule aiRule = new ParamFlowRule(SentinelConstant.questionAiExplain)
                .setParamIdx(0) // 第 0 个附加参数是登录用户 id
                .setCount(10)
                .setDurationInSec(60);

        ParamFlowRule agentRule = new ParamFlowRule(SentinelConstant.agentChat)
                .setParamIdx(0) // 第 0 个附加参数是登录用户 id
                .setCount(20)
                .setDurationInSec(60);
        return Arrays.asList(listRule, aiRule, agentRule);
    }

    /**
     * 默认熔断降级规则：单 IP 查看题目列表
     */
    private List<DegradeRule> defaultDegradeRules() {
        // grade=RT 时字段语义容易记反：count 是慢调用 RT 阈值（毫秒），
        // slowRatioThreshold 才是慢调用比例（必须落在 0~1，否则 isValidRule 直接丢弃整条规则）
        DegradeRule slowCallRule = new DegradeRule(SentinelConstant.listQuestionVOByPage)
                .setGrade(CircuitBreakerStrategy.SLOW_REQUEST_RATIO.getType())
                .setCount(3000) // RT 超过 3 秒算慢调用
                .setSlowRatioThreshold(0.2) // 慢调用比例大于 20%
                .setTimeWindow(60) // 熔断持续时间 60 秒
                .setStatIntervalMs(30 * 1000) // 统计时长 30 秒
                .setMinRequestAmount(10); // 最小请求数

        DegradeRule errorRateRule = new DegradeRule(SentinelConstant.listQuestionVOByPage)
                .setGrade(CircuitBreakerStrategy.ERROR_RATIO.getType())
                .setCount(0.1) // 异常率大于 10%
                .setTimeWindow(60) // 熔断持续时间 60 秒
                .setStatIntervalMs(30 * 1000) // 统计时长 30 秒
                .setMinRequestAmount(10); // 最小请求数

        // AI 讲解的慢阈值必须比列表接口高一个量级：真实模型十几秒出完算正常，
        // 用 3 秒当阈值会把「模型本来就这么慢」全部判成慢调用，熔断永远开着
        DegradeRule aiSlowCallRule = new DegradeRule(SentinelConstant.questionAiExplain)
                .setGrade(CircuitBreakerStrategy.SLOW_REQUEST_RATIO.getType())
                .setCount(20000) // RT 超过 20 秒算慢调用
                .setSlowRatioThreshold(0.5)
                .setTimeWindow(60)
                .setStatIntervalMs(60 * 1000) // 生成是低频操作，30 秒窗口内常常凑不满最小请求数
                .setMinRequestAmount(5);

        DegradeRule aiErrorRateRule = new DegradeRule(SentinelConstant.questionAiExplain)
                .setGrade(CircuitBreakerStrategy.ERROR_RATIO.getType())
                .setCount(0.5) // 异常率大于 50%：一次超时不该立刻熔断整条链路
                .setTimeWindow(60)
                .setStatIntervalMs(60 * 1000)
                .setMinRequestAmount(5);

        // Agent 一次对话可能串多轮模型 + 工具，阈值比单题讲解更宽松
        DegradeRule agentSlowCallRule = new DegradeRule(SentinelConstant.agentChat)
                .setGrade(CircuitBreakerStrategy.SLOW_REQUEST_RATIO.getType())
                .setCount(30000)
                .setSlowRatioThreshold(0.5)
                .setTimeWindow(60)
                .setStatIntervalMs(60 * 1000)
                .setMinRequestAmount(5);

        DegradeRule agentErrorRateRule = new DegradeRule(SentinelConstant.agentChat)
                .setGrade(CircuitBreakerStrategy.ERROR_RATIO.getType())
                .setCount(0.5)
                .setTimeWindow(60)
                .setStatIntervalMs(60 * 1000)
                .setMinRequestAmount(5);

        return Arrays.asList(slowCallRule, errorRateRule, aiSlowCallRule, aiErrorRateRule,
                agentSlowCallRule, agentErrorRateRule);
    }

    /**
     * 规则文件读写数据源注册：文件变更即热生效，Dashboard 上的调整回写文件
     * <p>
     * 热点参数规则只注册读数据源：1.8.6 的 WritableDataSourceRegistry 不支持参数规则的回写。
     */
    public void listenRules() throws Exception {
        // 普通限流规则：读写
        FileRefreshableDataSource<List<FlowRule>> flowRuleDataSource =
                new FileRefreshableDataSource<>(flowRulePath(), flowRuleListParser);
        FlowRuleManager.register2Property(flowRuleDataSource.getProperty());
        WritableDataSourceRegistry.registerFlowDataSource(
                new FileWritableDataSource<>(flowRulePath(), this::encodeJson));

        // 熔断降级规则：读写
        FileRefreshableDataSource<List<DegradeRule>> degradeRuleDataSource =
                new FileRefreshableDataSource<>(degradeRulePath(), degradeRuleListParser);
        DegradeRuleManager.register2Property(degradeRuleDataSource.getProperty());
        WritableDataSourceRegistry.registerDegradeDataSource(
                new FileWritableDataSource<>(degradeRulePath(), this::encodeJson));

        // 热点参数限流规则：只读
        FileRefreshableDataSource<List<ParamFlowRule>> paramFlowRuleDataSource =
                new FileRefreshableDataSource<>(paramFlowRulePath(), paramFlowRuleListParser);
        ParamFlowRuleManager.register2Property(paramFlowRuleDataSource.getProperty());
    }

    private String flowRulePath() {
        return new File(ruleDir, "FlowRule.json").getAbsolutePath();
    }

    private String degradeRulePath() {
        return new File(ruleDir, "DegradeRule.json").getAbsolutePath();
    }

    private String paramFlowRulePath() {
        return new File(ruleDir, "ParamFlowRule.json").getAbsolutePath();
    }

    private Converter<String, List<FlowRule>> flowRuleListParser = source -> JSON.parseObject(source,
            new TypeReference<List<FlowRule>>() {
            });
    private Converter<String, List<DegradeRule>> degradeRuleListParser = source -> JSON.parseObject(source,
            new TypeReference<List<DegradeRule>>() {
            });
    private Converter<String, List<ParamFlowRule>> paramFlowRuleListParser = source -> JSON.parseObject(source,
            new TypeReference<List<ParamFlowRule>>() {
            });

    private <T> String encodeJson(T t) {
        return JSON.toJSONString(t);
    }
}

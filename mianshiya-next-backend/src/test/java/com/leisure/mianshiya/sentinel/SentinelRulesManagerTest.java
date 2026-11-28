package com.leisure.mianshiya.sentinel;

import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.degrade.circuitbreaker.CircuitBreakerStrategy;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则文件与内存规则的一致性。
 * <p>
 * 不加载 Spring 上下文：文件数据源注册时会用文件内容覆盖内存规则，
 * 首次启动（规则文件为空）如果顺序写反，内存规则会被清空。
 */
class SentinelRulesManagerTest {

    @Test
    void shouldLoadDefaultRulesWhenRuleFilesAbsent() throws Exception {
        File ruleDir = new File(System.getProperty("user.dir"), "sentinel");
        // 规则文件是运行时产物，删掉以模拟首次启动
        for (String name : new String[]{"FlowRule.json", "DegradeRule.json", "ParamFlowRule.json"}) {
            File file = new File(ruleDir, name);
            if (file.exists() && !file.delete()) {
                throw new IllegalStateException("无法删除规则文件：" + file);
            }
        }

        new SentinelRulesManager().initRules();

        List<ParamFlowRule> paramFlowRules = ParamFlowRuleManager.getRules();
        List<DegradeRule> degradeRules = DegradeRuleManager.getRules();
        assertEquals(3, paramFlowRules.size(), "热点参数限流规则被空规则文件覆盖了");
        assertEquals(6, degradeRules.size(), "熔断降级规则被 Sentinel isValidRule 丢弃了");
        ParamFlowRule listRule = paramFlowRuleFor(SentinelConstant.listQuestionVOByPage, paramFlowRules);
        ParamFlowRule aiRule = paramFlowRuleFor(SentinelConstant.questionAiExplain, paramFlowRules);
        assertEquals(60, listRule.getCount());
        // AI 讲解按登录用户限流：一次生成占模型额度，配额必须比列表接口紧
        assertEquals(10, aiRule.getCount());
        // Agent 一次会话会串多轮模型调用，按登录用户限流且比单题讲解略宽
        ParamFlowRule agentRule = paramFlowRuleFor(SentinelConstant.agentChat, paramFlowRules);
        assertEquals(20, agentRule.getCount());
        // 慢调用阈值 20 秒：模型十几秒出完算正常，用列表接口的 3 秒会熔断到永远不再放行
        DegradeRule aiSlowRule = degradeRuleFor(SentinelConstant.questionAiExplain,
                CircuitBreakerStrategy.SLOW_REQUEST_RATIO.getType(), degradeRules);
        assertEquals(20000, aiSlowRule.getCount(), 0.001);
        assertEquals(5, aiSlowRule.getMinRequestAmount());
        // Agent 链路含工具调用，慢阈值还要再放宽一档
        DegradeRule agentSlowRule = degradeRuleFor(SentinelConstant.agentChat,
                CircuitBreakerStrategy.SLOW_REQUEST_RATIO.getType(), degradeRules);
        assertEquals(30000, agentSlowRule.getCount(), 0.001);
        assertEquals(5, agentSlowRule.getMinRequestAmount());
        assertTrue(new File(ruleDir, "ParamFlowRule.json").length() > 2);
    }

    private ParamFlowRule paramFlowRuleFor(String resource, List<ParamFlowRule> rules) {
        return rules.stream()
                .filter(rule -> resource.equals(rule.getResource()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少资源 " + resource + " 的热点参数限流规则"));
    }

    private DegradeRule degradeRuleFor(String resource, int grade, List<DegradeRule> rules) {
        return rules.stream()
                .filter(rule -> resource.equals(rule.getResource()) && rule.getGrade() == grade)
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少资源 " + resource + " 的熔断规则"));
    }
}

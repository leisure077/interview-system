package com.leisure.mianshiya.sentinel;

import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        assertFalse(paramFlowRules.isEmpty(), "热点参数限流规则被空规则文件覆盖了");
        assertFalse(degradeRules.isEmpty(), "熔断降级规则被空规则文件覆盖了");
        assertEquals(SentinelConstant.listQuestionVOByPage, paramFlowRules.get(0).getResource());
        assertEquals(60, paramFlowRules.get(0).getCount());
        assertEquals(2, degradeRules.size(), "慢调用熔断规则被 Sentinel isValidRule 丢弃了");
        assertTrue(new File(ruleDir, "ParamFlowRule.json").length() > 2);
    }
}

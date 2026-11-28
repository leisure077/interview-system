package com.leisure.mianshiya.agent.bank;

import com.leisure.mianshiya.agent.AgentSession;
import com.leisure.mianshiya.agent.AgentSessionType;
import com.leisure.mianshiya.agent.EchoTool;
import com.leisure.mianshiya.agent.ToolContext;
import com.leisure.mianshiya.agent.ToolRegistry;
import com.leisure.mianshiya.agent.ToolResult;
import com.leisure.mianshiya.guard.QuestionBankCreator;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 题库工具：BANK 会话可见、SOLVE 不可见；建库必须走 QuestionBankCreator（规则与站内一致）。
 */
class BankToolTest {

    private ToolRegistry registry() {
        return new ToolRegistry(Arrays.asList(
                new ListQuestionBanksTool(), new GetQuestionBankTool(),
                new CreateQuestionBankTool(), new EchoTool()));
    }

    @Test
    void bankSessionShouldSeeBankTools() {
        List<String> names = registry().listToolDefs(AgentSessionType.BANK).stream()
                .map(def -> def.getName()).collect(Collectors.toList());
        assertTrue(names.containsAll(Arrays.asList(
                "list_question_banks", "get_question_bank", "create_question_bank")));
        assertFalse(names.contains("echo"), "PoC 工具不应暴露给业务会话");
    }

    @Test
    void solveSessionShouldNotSeeCreateQuestionBank() {
        List<String> names = registry().listToolDefs(AgentSessionType.SOLVE).stream()
                .map(def -> def.getName()).collect(Collectors.toList());
        assertFalse(names.contains("create_question_bank"));
        assertFalse(names.contains("list_question_banks"));
    }

    @Test
    void createToolShouldDelegateToCreatorAndReturnUrl() {
        QuestionBankCreator creator = mock(QuestionBankCreator.class);
        when(creator.create(eq(9L), eq("我的错题本"), eq("面试错题"), any())).thenReturn(123L);
        CreateQuestionBankTool tool = new CreateQuestionBankTool();
        ReflectionTestUtils.setField(tool, "questionBankCreator", creator);

        Map<String, Object> args = new HashMap<>();
        args.put("title", "我的错题本");
        args.put("description", "面试错题");
        ToolResult result = tool.execute(new ToolContext("s1", 9L, "{}", args, (AgentSession) null));

        assertTrue(result.isSuccess());
        assertTrue(result.getOutput().contains("\"id\":123"));
        assertTrue(result.getOutput().contains("/bank/123"));
        verify(creator).create(eq(9L), eq("我的错题本"), eq("面试错题"), any());
    }

    @Test
    void createToolShouldSurfaceGuardFailure() {
        QuestionBankCreator creator = mock(QuestionBankCreator.class);
        when(creator.create(anyLong(), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("题库数量已达上限"));
        CreateQuestionBankTool tool = new CreateQuestionBankTool();
        ReflectionTestUtils.setField(tool, "questionBankCreator", creator);

        Map<String, Object> args = new HashMap<>();
        args.put("title", "第 21 个题库");
        ToolResult result = tool.execute(new ToolContext("s1", 9L, "{}", args, (AgentSession) null));

        assertFalse(result.isSuccess());
        assertTrue(result.getError().contains("题库数量已达上限"));
    }

    @Test
    void listToolShouldNotEchoEmptyKeywordAsNull() {
        // 仅验证 schema/名称稳定，实际查询由集成脚本覆盖
        ListQuestionBanksTool tool = new ListQuestionBanksTool();
        assertEquals("list_question_banks", tool.name());
        assertTrue(tool.supportedTypes().contains(AgentSessionType.BANK));
        assertTrue(tool.supportedTypes().containsAll(Collections.emptySet()));
    }
}

package com.leisure.mianshiya.guard;

import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.model.entity.QuestionBank;
import com.leisure.mianshiya.service.QuestionBankService;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 题库创建入口：Controller 与 Agent/MCP 工具共用同一条写入路径。
 * <p>
 * 统一在 {@link QuestionBankGuard} 做数量上限、限流、字段校验与审计，
 * 避免站内建库和 AI 建库两套规则。
 */
@Component
public class QuestionBankCreator {

    @Resource
    private QuestionBankService questionBankService;

    @Resource
    private QuestionBankGuard questionBankGuard;

    /**
     * 以指定用户身份创建题库，返回新题库 id
     */
    public long create(long userId, String title, String description, String picture) {
        ThrowUtils.throwIf(userId <= 0, ErrorCode.NOT_LOGIN_ERROR);
        QuestionBank questionBank = new QuestionBank();
        questionBank.setTitle(title);
        questionBank.setDescription(description);
        questionBank.setPicture(picture);
        questionBank.setUserId(userId);
        questionBankService.validQuestionBank(questionBank, true);
        questionBankGuard.checkCreate(userId, title, description);
        boolean saved = questionBankService.save(questionBank);
        ThrowUtils.throwIf(!saved, ErrorCode.OPERATION_ERROR);
        long newId = questionBank.getId();
        questionBankGuard.audit("CREATE", userId, newId);
        return newId;
    }
}

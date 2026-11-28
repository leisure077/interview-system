package com.leisure.mianshiya.guard;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.config.QuestionBankGuardProperties;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.model.entity.QuestionBank;
import com.leisure.mianshiya.service.QuestionBankService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 题库防滥用守卫：数量上限、建库限流、字段校验、审计日志。
 * <p>
 * 阈值全部来自 {@link QuestionBankGuardProperties}，不在此处硬编码。
 * Controller 与 Agent 工具共用这一层，避免两套规则不一致。
 */
@Component
@Slf4j
public class QuestionBankGuard {

    /**
     * 审计日志文件（相对后端工作目录）
     */
    private static final Path AUDIT_FILE = Path.of("logs", "bank-audit.log");

    @Resource
    private QuestionBankGuardProperties properties;

    @Resource
    private QuestionBankService questionBankService;

    /**
     * 每个用户的建库时间戳队列，用于每分钟限流
     */
    private final Map<Long, Deque<Long>> createRecords = new ConcurrentHashMap<>();

    /**
     * 建库前校验：数量上限、限流、字段合法性
     */
    public void checkCreate(Long userId, String title, String description) {
        ThrowUtils.throwIf(userId == null, ErrorCode.NOT_LOGIN_ERROR);
        ThrowUtils.throwIf(StringUtils.isBlank(title), ErrorCode.PARAMS_ERROR, "题库标题不能为空");
        ThrowUtils.throwIf(title.length() > properties.getTitleMaxLength(), ErrorCode.PARAMS_ERROR, "标题过长");
        if (description != null) {
            ThrowUtils.throwIf(description.length() > properties.getDescriptionMaxLength(),
                    ErrorCode.PARAMS_ERROR, "描述过长");
        }
        // 只统计「自建题库」：平台默认题库 userId=0（全用户公有），不在任何用户名下，天然不计入限额
        long count = questionBankService.count(new QueryWrapper<QuestionBank>().eq("userId", userId));
        ThrowUtils.throwIf(count >= properties.getMaxPerUser(),
                ErrorCode.OPERATION_ERROR, "题库数量已达上限");
        checkCreateRate(userId);
    }

    /**
     * 每分钟建库频次校验
     */
    private void checkCreateRate(Long userId) {
        long now = System.currentTimeMillis();
        long windowStart = now - 60_000L;
        Deque<Long> records = createRecords.computeIfAbsent(userId, key -> new ArrayDeque<>());
        synchronized (records) {
            while (!records.isEmpty() && records.peekFirst() < windowStart) {
                records.pollFirst();
            }
            ThrowUtils.throwIf(records.size() >= properties.getCreatePerMinute(),
                    ErrorCode.OPERATION_ERROR, "操作过于频繁，请稍后再试");
            records.addLast(now);
        }
    }

    /**
     * 写审计日志，失败只记主日志，不影响业务
     */
    public void audit(String operation, Long userId, Long bankId) {
        String line = String.format("%s operation=%s userId=%s bankId=%s%n",
                LocalDateTime.now(), operation, userId, bankId);
        try {
            Files.createDirectories(AUDIT_FILE.getParent());
            Files.write(AUDIT_FILE, line.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            log.warn("写入题库审计日志失败：{}", line, e);
        }
    }
}

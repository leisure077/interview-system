package com.leisure.mianshiya.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.leisure.mianshiya.common.BaseResponse;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.common.ResultUtils;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.model.dto.userQuestionPractice.UserQuestionPracticeQueryRequest;
import com.leisure.mianshiya.model.dto.userQuestionPractice.UserQuestionPracticeRecordRequest;
import com.leisure.mianshiya.model.entity.UserQuestionPractice;
import com.leisure.mianshiya.model.entity.User;
import com.leisure.mianshiya.model.vo.UserPracticeCalendarVO;
import com.leisure.mianshiya.model.vo.UserPracticeStatsVO;
import com.leisure.mianshiya.model.vo.UserQuestionPracticeVO;
import com.leisure.mianshiya.service.UserQuestionPracticeService;
import java.util.stream.Collectors;
import com.leisure.mianshiya.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;

/**
 * 用户题目练习记录接口
 */
@RestController
@RequestMapping("/practice")
@Slf4j
public class UserQuestionPracticeController {

    @Resource
    private UserQuestionPracticeService userQuestionPracticeService;

    @Resource
    private UserService userService;

    /**
     * 记录/更新练习
     */
    @PostMapping("/record")
    public BaseResponse<Boolean> recordPractice(
            @RequestBody UserQuestionPracticeRecordRequest request,
            HttpServletRequest httpRequest) {
        ThrowUtils.throwIf(request == null, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(httpRequest);
        userQuestionPracticeService.recordPractice(request, loginUser.getId());
        return ResultUtils.success(true);
    }

    /**
     * 获取用户刷题统计
     */
    @GetMapping("/stats")
    public BaseResponse<UserPracticeStatsVO> getPracticeStats(HttpServletRequest request) {
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(userQuestionPracticeService.getUserPracticeStats(loginUser.getId()));
    }

    /**
     * 获取年度刷题日历（打卡日期 + 连续天数）
     *
     * @param year 年份，为空表示当前年份
     */
    @GetMapping("/calendar")
    public BaseResponse<UserPracticeCalendarVO> getPracticeCalendar(Integer year, HttpServletRequest request) {
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(userQuestionPracticeService.getPracticeCalendar(loginUser.getId(), year));
    }

    /**
     * 分页获取练习记录
     */
    @PostMapping("/list/page")
    public BaseResponse<Page<UserQuestionPracticeVO>> listPracticeByPage(
            @RequestBody UserQuestionPracticeQueryRequest queryRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest == null, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        queryRequest.setUserId(loginUser.getId());
        long current = queryRequest.getCurrent();
        long size = queryRequest.getPageSize();
        ThrowUtils.throwIf(size > 20, ErrorCode.PARAMS_ERROR);
        Page<UserQuestionPractice> practicePage = userQuestionPracticeService.page(
                new Page<>(current, size),
                userQuestionPracticeService.getQueryWrapper(queryRequest));
        Page<UserQuestionPracticeVO> voPage = new Page<>(practicePage.getCurrent(), practicePage.getSize(), practicePage.getTotal());
        voPage.setRecords(practicePage.getRecords().stream()
                .map(UserQuestionPracticeVO::objToVo)
                .collect(Collectors.toList()));
        return ResultUtils.success(voPage);
    }

    /**
     * 获取某道题的练习状态
     */
    @GetMapping("/question/status")
    public BaseResponse<UserQuestionPracticeVO> getQuestionPracticeStatus(
            long questionId, HttpServletRequest request) {
        ThrowUtils.throwIf(questionId <= 0, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(
                userQuestionPracticeService.getPracticeStatus(loginUser.getId(), questionId));
    }
}

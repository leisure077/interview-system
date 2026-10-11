package com.leisure.mianshiya.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.leisure.mianshiya.cache.MultiLevelCache;
import com.leisure.mianshiya.cache.MultiLevelCacheStats;
import com.leisure.mianshiya.common.BaseResponse;
import com.leisure.mianshiya.common.ResultUtils;
import com.leisure.mianshiya.constant.UserConstant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

/**
 * 缓存运维接口
 */
@RestController
@RequestMapping("/cache")
@Slf4j
public class CacheController {

    @Resource
    private MultiLevelCache multiLevelCache;

    /**
     * 多级缓存命中快照。计数器是进程内的，重启后归零，所以每一轮压测前重启后端就等于重置口径。
     */
    @GetMapping("/stats")
    @SaCheckRole(UserConstant.ADMIN_ROLE)
    public BaseResponse<MultiLevelCacheStats> getCacheStats() {
        return ResultUtils.success(multiLevelCache.getStats());
    }
}

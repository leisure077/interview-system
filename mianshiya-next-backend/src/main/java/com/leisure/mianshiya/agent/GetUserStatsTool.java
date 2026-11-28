package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.model.vo.UserPracticeStatsVO;
import com.leisure.mianshiya.service.UserQuestionPracticeService;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Set;

/**
 * 用户刷题统计工具：只读，按 userId 隔离，不返回其他用户数据。
 */
@Component
public class GetUserStatsTool implements Tool {

    @Resource
    private UserQuestionPracticeService userQuestionPracticeService;

    @Override
    public String name() {
        return "get_user_stats";
    }

    @Override
    public String description() {
        return "查询当前用户的刷题统计（已练习、已完成、已掌握、总用时）。用于调整讲解深度和鼓励。";
    }

    @Override
    public String inputSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public Set<AgentSessionType> supportedTypes() {
        return java.util.EnumSet.of(AgentSessionType.SOLVE);
    }

    @Override
    public ToolResult execute(ToolContext context) {
        UserPracticeStatsVO stats = userQuestionPracticeService.getUserPracticeStats(context.getUserId());
        if (stats == null) {
            return ToolResult.ok("暂无刷题统计");
        }
        return ToolResult.ok("已练习：" + stats.getPracticedCount()
                + " 题；已完成：" + stats.getCompletedCount()
                + " 题；已掌握：" + stats.getMasteredCount()
                + " 题；总用时：" + stats.getTotalTimeSpent() + " 秒");
    }
}

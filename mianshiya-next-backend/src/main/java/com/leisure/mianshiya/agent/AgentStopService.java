package com.leisure.mianshiya.agent;

import com.leisure.mianshiya.constant.RedisConstant;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.concurrent.TimeUnit;

/**
 * 会话停止信号：HTTP 停止接口写标记，Harness 每步检查后提前收尾。
 * <p>
 * 用 Redis 而不是 JVM 内存，是为了多实例部署时停止请求可能落在另一台机器上。
 */
@Component
public class AgentStopService {

    private static final long STOP_TTL_SECONDS = 60L;

    @Resource
    private RedissonClient redissonClient;

    public void stop(String sessionId) {
        if (sessionId == null) {
            return;
        }
        RBucket<String> bucket = redissonClient.getBucket(RedisConstant.getAiStopKey(sessionId));
        bucket.set("1", STOP_TTL_SECONDS, TimeUnit.SECONDS);
    }

    public boolean isStopped(String sessionId) {
        if (sessionId == null) {
            return false;
        }
        return redissonClient.getBucket(RedisConstant.getAiStopKey(sessionId)).isExists();
    }

    public void clear(String sessionId) {
        if (sessionId != null) {
            redissonClient.getBucket(RedisConstant.getAiStopKey(sessionId)).delete();
        }
    }
}

package com.leisure.mianshiya.constant;

/**
 * Redis 常量
 */
public interface RedisConstant {

    /**
     * 用户刷题打卡日历的 Redis key 前缀（按年切分，值为 BitMap）
     */
    String USER_PRACTICE_CALENDAR_REDIS_KEY_PREFIX = "user:practice_calendar";

    /**
     * 获取用户刷题打卡日历的 Redis Key
     * @param year 年份
     * @param userId 用户 id
     * @return 拼接好的 Redis Key
     */
    static String getUserPracticeCalendarKey(int year, long userId) {
        return String.format("%s:%s:%s", USER_PRACTICE_CALENDAR_REDIS_KEY_PREFIX, year, userId);
    }

    /**
     * 题目详情缓存的 Redis key 前缀
     */
    String QUESTION_DETAIL_REDIS_KEY_PREFIX = "question:detail";

    /**
     * 获取题目详情缓存的 Redis Key
     * @param questionId 题目 id
     * @return 拼接好的 Redis Key
     */
    static String getQuestionDetailRedisKey(long questionId) {
        return String.format("%s:%s", QUESTION_DETAIL_REDIS_KEY_PREFIX, questionId);
    }

    /**
     * 题库详情缓存的 Redis key 前缀
     */
    String QUESTION_BANK_DETAIL_REDIS_KEY_PREFIX = "questionBank:detail";

    /**
     * 题库详情缓存版本号 key 前缀。
     * <p>
     * 题库详情按「是否带题目列表 + 分页参数」有多种 key，变更时无法枚举出全部变体去删，
     * 所以改成把版本号拼进 key：数据一变就递增版本，旧 key 直接失去引用、等 TTL 自然回收。
     */
    String QUESTION_BANK_DETAIL_VERSION_KEY_PREFIX = "questionBank:detail:version";

    /**
     * 获取题库详情缓存版本号 key
     */
    static String getBankDetailVersionKey(long questionBankId) {
        return String.format("%s:%s", QUESTION_BANK_DETAIL_VERSION_KEY_PREFIX, questionBankId);
    }

    /**
     * 获取题库详情缓存的 Redis Key
     *
     * @param questionBankId      题库 id
     * @param version             缓存版本号
     * @param needQueryQuestionList 是否关联查询题目列表
     * @param current             题目列表页号
     * @param pageSize            题目列表页大小
     */
    static String getBankDetailRedisKey(long questionBankId, long version, boolean needQueryQuestionList,
                                        long current, long pageSize) {
        return String.format("%s:%s:v%s:%s:%s:%s", QUESTION_BANK_DETAIL_REDIS_KEY_PREFIX, questionBankId,
                version, needQueryQuestionList, current, pageSize);
    }

    /**
     * 题目 AI 讲解缓存的 Redis key 前缀。
     * <p>
     * 版本号拼进 key：改提示词等于换了一份结果，旧版本的 key 整体失去引用、等自己的 TTL 回收。
     */
    String QUESTION_EXPLAIN_REDIS_KEY_PREFIX = "question:explain";

    /**
     * 获取题目 AI 讲解缓存的 Redis Key
     *
     * @param questionId    题目 id
     * @param promptVersion 提示词版本（本身已带 v 前缀，如 v1）
     */
    static String getQuestionExplainRedisKey(long questionId, String promptVersion) {
        return String.format("%s:%s:%s", QUESTION_EXPLAIN_REDIS_KEY_PREFIX, questionId, promptVersion);
    }

    /**
     * 本地缓存失效广播频道：任一实例删缓存后，其它实例据此清掉自己的 L1
     */
    String CACHE_L1_EVICT_TOPIC = "cache:l1:evict";

    /**
     * 热点 Key 提升广播频道：某实例首次判定 key 为热点时广播，
     * 其它实例据此从 L2 预热到自己的 L1，实现跨实例热点协同。
     * <p>
     * 用 Redis Pub/Sub 而非京东 HotKey Worker + Etcd 架构：对当前业务体量（面试题平台，QPS 千级以内）
     * 零额外组件、代码量仅几十行、消息体只有 key 字符串，ROI 远高于引入重型中间件。
     * 如果未来 QPS 膨胀到万级以上，再考虑升级到成熟 HotKey 方案。
     */
    String CACHE_L1_HOT_PROMOTE_TOPIC = "cache:l1:hot:promote";

    /**
     * Agent 会话停止标记前缀（TTL 60s，Loop 每步检查）
     */
    String AI_STOP_REDIS_KEY_PREFIX = "ai:stop";

    /**
     * 获取会话停止标记 key
     */
    static String getAiStopKey(String sessionId) {
        return String.format("%s:%s", AI_STOP_REDIS_KEY_PREFIX, sessionId);
    }

    /**
     * Agent 日配额前缀，按用户 + 日期切分
     */
    String AI_QUOTA_REDIS_KEY_PREFIX = "ai:quota";

    /**
     * 获取用户某日的配额 key（fields：tokens / turns）
     */
    static String getAiQuotaKey(long userId, String date) {
        return String.format("%s:%s:%s", AI_QUOTA_REDIS_KEY_PREFIX, userId, date);
    }

    /**
     * RAG 检索结果缓存前缀
     */
    String AI_RAG_CACHE_REDIS_KEY_PREFIX = "ai:rag";

    /**
     * 获取 RAG 检索缓存 key
     */
    static String getAiRagCacheKey(String indexName, String queryHash) {
        return String.format("%s:%s:%s", AI_RAG_CACHE_REDIS_KEY_PREFIX, indexName, queryHash);
    }
}

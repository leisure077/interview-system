package com.leisure.mianshiya.cache;

import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.model.vo.QuestionBankVO;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.function.Supplier;

/**
 * 题库详情的缓存入口。
 * <p>
 * 题库详情有两种脏数据来源：题库本身被编辑，以及题库下的题目被增删、题目内容被改。
 * 后者会让「带题目列表」的那份缓存过期，而列表的分页参数组合又是枚举不完的，没法逐个删 key。
 * 所以这里给每个题库维护一个版本号并拼进 key：数据一变就自增版本，旧版本的 key 整体失去引用，
 * 等自己的 TTL 回收即可，不需要精确删除。
 */
@Component
public class BankDetailCache {

    /**
     * 题库详情 L2 过期秒数。版本失效已经覆盖了变更场景，这里的 TTL 只兜「版本没被 bump 到」的意外
     */
    private static final long BANK_DETAIL_TTL_SECONDS = 30 * 60L;

    @Resource
    private MultiLevelCache multiLevelCache;

    @Resource
    private RedissonClient redissonClient;

    /**
     * 读题库详情，未命中时由 loader 回源
     */
    public QuestionBankVO getOrLoad(long questionBankId, boolean needQueryQuestionList, long current,
                                   long pageSize, Supplier<QuestionBankVO> loader) {
        String key = RedisConstant.getBankDetailRedisKey(questionBankId, currentVersion(questionBankId),
                needQueryQuestionList, current, pageSize);
        return multiLevelCache.get(key, QuestionBankVO.class, BANK_DETAIL_TTL_SECONDS, loader);
    }

    /**
     * 作废某个题库详情的全部缓存变体（递增版本号）。
     * <p>
     * 题库编辑/删除、题库下题目的增删、题目内容变更都要调用，漏掉一处就会读到旧数据。
     */
    public void refresh(Long questionBankId) {
        if (questionBankId == null || questionBankId <= 0) {
            return;
        }
        versionHolder(questionBankId).incrementAndGet();
    }

    private long currentVersion(long questionBankId) {
        return versionHolder(questionBankId).get();
    }

    private RAtomicLong versionHolder(long questionBankId) {
        return redissonClient.getAtomicLong(RedisConstant.getBankDetailVersionKey(questionBankId));
    }
}

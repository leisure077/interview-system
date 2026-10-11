package com.leisure.mianshiya.cache;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.model.entity.QuestionBank;
import com.leisure.mianshiya.model.entity.QuestionBankQuestion;
import com.leisure.mianshiya.model.vo.QuestionBankVO;
import com.leisure.mianshiya.service.QuestionBankQuestionService;
import com.leisure.mianshiya.service.QuestionBankService;
import com.leisure.mianshiya.service.QuestionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 题库详情缓存的失效路径测试。
 * <p>
 * 多级缓存最怕的不是慢，是改完数据还读到旧的：题库改名、题目增删、题目内容变更三条路都会
 * 让「题库详情 + 它带出的题目列表」变脏，所以三条路都要有断言盯着。
 * 用例带事务，写完即回滚，不会在共享开发库里留下数据。
 */
@SpringBootTest
@Transactional(rollbackFor = Exception.class)
public class BankDetailCacheTest {

    /**
     * 只用来造 key 的假题库 id，库里不存在
     */
    private static final long FAKE_BANK_ID = 990000003L;

    @Resource
    private BankDetailCache bankDetailCache;

    @Resource
    private QuestionBankService questionBankService;

    @Resource
    private QuestionBankQuestionService questionBankQuestionService;

    @Resource
    private QuestionService questionService;

    @Resource
    private RedissonClient redissonClient;

    private final List<Long> versionKeysToClean = new ArrayList<>();

    @Test
    void bankAndRelationWritesShouldInvalidateBankDetailCache() {
        QuestionBank bank = new QuestionBank();
        bank.setTitle("缓存测试题库");
        bank.setUserId(1L);
        questionBankService.save(bank);
        long bankId = bank.getId();
        versionKeysToClean.add(bankId);

        Assertions.assertEquals(0L, versionOf(bankId));

        // 1. 题库改名
        bank.setTitle("改过名的题库");
        questionBankService.updateById(bank);
        Assertions.assertEquals(1L, versionOf(bankId), "题库编辑没有作废详情缓存");

        // 2. 题目加入题库
        QuestionBankQuestion relation = new QuestionBankQuestion();
        relation.setQuestionBankId(bankId);
        relation.setQuestionId(FAKE_BANK_ID);
        relation.setUserId(1L);
        questionBankQuestionService.save(relation);
        Assertions.assertEquals(2L, versionOf(bankId), "新增题目没有作废题库详情缓存");

        // 3. 题目移出题库
        questionBankQuestionService.removeById(relation.getId());
        Assertions.assertEquals(3L, versionOf(bankId), "移除题目没有作废题库详情缓存");

        // 4. 删除题库
        questionBankService.removeById(bankId);
        Assertions.assertEquals(4L, versionOf(bankId), "删除题库没有作废详情缓存");
    }

    /**
     * 题目内容变了，题库详情里带出的题目列表（标题、难度）同样是脏数据
     */
    @Test
    void questionChangeShouldInvalidateRelatedBankCache() {
        // 取真实存在的一条关联关系，只读不写
        QuestionBankQuestion relation = questionBankQuestionService.list(
                Wrappers.lambdaQuery(QuestionBankQuestion.class).last("limit 1")).stream()
                .findFirst().orElse(null);
        Assertions.assertNotNull(relation, "题库题目关联表为空，无法验证失效链路");
        long bankId = relation.getQuestionBankId();

        long versionBefore = versionOf(bankId);
        questionService.invalidateQuestionCache(relation.getQuestionId());
        Assertions.assertTrue(versionOf(bankId) > versionBefore,
                "题目变更没有作废所属题库的详情缓存");
    }

    /**
     * 版本一变 key 就变，旧版本的数据不会再被读到；同一版本内只回源一次
     */
    @Test
    void getOrLoadShouldServeRepeatReadFromCache() {
        versionKeysToClean.add(FAKE_BANK_ID);
        AtomicInteger loadCount = new AtomicInteger();

        bankDetailCache.getOrLoad(FAKE_BANK_ID, true, 1, 200, () -> {
            loadCount.incrementAndGet();
            return buildVO("第一次标题");
        });
        QuestionBankVO second = bankDetailCache.getOrLoad(FAKE_BANK_ID, true, 1, 200, () -> {
            loadCount.incrementAndGet();
            return buildVO("不该被读到的标题");
        });

        Assertions.assertEquals(1, loadCount.get(), "第二次读没有命中缓存");
        Assertions.assertEquals("第一次标题", second.getTitle());

        // 作废之后必须回到 loader，拿到新数据
        bankDetailCache.refresh(FAKE_BANK_ID);
        QuestionBankVO afterRefresh = bankDetailCache.getOrLoad(FAKE_BANK_ID, true, 1, 200, () -> {
            loadCount.incrementAndGet();
            return buildVO("改名后的标题");
        });
        Assertions.assertEquals(2, loadCount.get(), "作废之后仍然读到旧缓存");
        Assertions.assertEquals("改名后的标题", afterRefresh.getTitle());
    }

    private QuestionBankVO buildVO(String title) {
        QuestionBankVO vo = new QuestionBankVO();
        vo.setId(FAKE_BANK_ID);
        vo.setTitle(title);
        return vo;
    }

    private long versionOf(long questionBankId) {
        RAtomicLong versionHolder = redissonClient.getAtomicLong(
                RedisConstant.getBankDetailVersionKey(questionBankId));
        return versionHolder.get();
    }

    /**
     * Redis 不受事务管辖，版本号要手动清掉，避免在共享实例里越积越多
     */
    @AfterEach
    void cleanUpVersionKeys() {
        versionKeysToClean.forEach(questionBankId -> redissonClient
                .getAtomicLong(RedisConstant.getBankDetailVersionKey(questionBankId))
                .delete());
        versionKeysToClean.clear();
    }
}

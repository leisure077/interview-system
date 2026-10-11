package com.leisure.mianshiya.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.ai.AiPromptFactory;
import com.leisure.mianshiya.ai.AiProvider;
import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.cache.MultiLevelCache;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.mapper.QuestionAiAnalysisMapper;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.model.entity.QuestionAiAnalysis;
import com.leisure.mianshiya.model.vo.QuestionAiAnalysisVO;
import com.leisure.mianshiya.service.QuestionAiAnalysisService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

/**
 * 题目 AI 讲解服务。
 * <p>
 * 读路径是三级：多级缓存 -> 数据库里已经生成过的结果 -> 现场调模型生成并落库。
 * 一次生成只在最内层发生，所以「同题第二个人来看」既不占缓存回源也不占模型额度。
 * <p>
 * 这里的缓存复用 {@link MultiLevelCache} 的单飞锁：同一道题并发首次访问时只有一个线程真的去生成，
 * 其它线程等锁释放后直接读到那份结果 —— 换成真实 provider 后，这条锁就是「一次生成而不是 N 次」的保证。
 */
@Slf4j
@Service
public class QuestionAiAnalysisServiceImpl extends ServiceImpl<QuestionAiAnalysisMapper, QuestionAiAnalysis>
        implements QuestionAiAnalysisService {

    @Resource
    private MultiLevelCache multiLevelCache;

    @Resource
    private AiPromptFactory aiPromptFactory;

    @Resource
    private AiProperties aiProperties;

    @Resource
    private AiProvider aiProvider;

    @Override
    public QuestionAiAnalysisVO getExplainVO(Question question) {
        ThrowUtils.throwIf(question == null || question.getId() == null, ErrorCode.PARAMS_ERROR, "题目不能为空");
        String promptVersion = aiPromptFactory.promptVersion();
        String key = RedisConstant.getQuestionExplainRedisKey(question.getId(), promptVersion);
        return multiLevelCache.get(key, QuestionAiAnalysisVO.class, aiProperties.getExplainCacheTtlSeconds(),
                () -> loadFromDbOrGenerate(question, promptVersion));
    }

    @Override
    public void invalidate(Long questionId) {
        if (questionId == null) {
            return;
        }
        String promptVersion = aiPromptFactory.promptVersion();
        multiLevelCache.evict(RedisConstant.getQuestionExplainRedisKey(questionId, promptVersion));
        // 只作废当前版本：旧版本的行留着当成本追溯，也不再会被读到（key 里带版本）
        boolean removed = this.remove(Wrappers.lambdaQuery(QuestionAiAnalysis.class)
                .eq(QuestionAiAnalysis::getQuestionId, questionId)
                .eq(QuestionAiAnalysis::getPromptVersion, promptVersion));
        log.info("题目 {} 内容变更，已作废当前版本 {} 的 AI 讲解：{}", questionId, promptVersion, removed);
    }

    /**
     * 数据库有当前版本的结果就直接用，没有才真的生成一次并落库
     */
    QuestionAiAnalysisVO loadFromDbOrGenerate(Question question, String promptVersion) {
        QuestionAiAnalysis existing = queryByQuestionAndVersion(question.getId(), promptVersion);
        if (existing != null) {
            return QuestionAiAnalysisVO.objToVo(existing);
        }
        long start = System.currentTimeMillis();
        AiReply reply = aiProvider.complete(aiPromptFactory.build(question));
        long costMs = System.currentTimeMillis() - start;

        QuestionAiAnalysis generated = new QuestionAiAnalysis();
        generated.setQuestionId(question.getId());
        generated.setPromptVersion(promptVersion);
        generated.setProvider(aiProvider.providerName());
        generated.setModelCode(aiProvider.modelCode());
        generated.setContent(reply.getContent());
        generated.setInputTokens(reply.getInputTokens());
        generated.setOutputTokens(reply.getOutputTokens());
        generated.setCostMs(costMs);
        try {
            boolean saved = this.save(generated);
            ThrowUtils.throwIf(!saved, ErrorCode.OPERATION_ERROR, "AI 讲解落库失败");
        } catch (DuplicateKeyException e) {
            // 单飞锁的租约 30 秒，比一次慢生成短时，两个实例会同时走到这里；谁先落库算谁，
            // 后到的直接复用已落库的结果，不留两份账
            QuestionAiAnalysis concurrent = queryByQuestionAndVersion(question.getId(), promptVersion);
            ThrowUtils.throwIf(concurrent == null, ErrorCode.OPERATION_ERROR, "AI 讲解落库冲突后仍查不到结果");
            log.warn("题目 {} 的 AI 讲解被并发重复生成，复用先落库的那份", question.getId());
            return QuestionAiAnalysisVO.objToVo(concurrent);
        }
        log.info("题目 {} 生成 AI 讲解完成：provider={}, token 输入 {} 输出 {}，耗时 {}ms",
                question.getId(), aiProvider.providerName(), reply.getInputTokens(), reply.getOutputTokens(), costMs);
        return QuestionAiAnalysisVO.objToVo(generated);
    }

    private QuestionAiAnalysis queryByQuestionAndVersion(Long questionId, String promptVersion) {
        return this.getOne(Wrappers.lambdaQuery(QuestionAiAnalysis.class)
                .eq(QuestionAiAnalysis::getQuestionId, questionId)
                .eq(QuestionAiAnalysis::getPromptVersion, promptVersion)
                .last("limit 1"));
    }
}

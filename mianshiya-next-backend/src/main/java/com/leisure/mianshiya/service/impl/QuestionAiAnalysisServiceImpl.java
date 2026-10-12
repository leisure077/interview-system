package com.leisure.mianshiya.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leisure.mianshiya.ai.AiPrompt;
import com.leisure.mianshiya.ai.AiPromptFactory;
import com.leisure.mianshiya.ai.AiProperties;
import com.leisure.mianshiya.ai.AiProvider;
import com.leisure.mianshiya.ai.AiReply;
import com.leisure.mianshiya.ai.AiStreamChunker;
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
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicBoolean;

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

    /** 降级要点最多列几条，和提示词里「要点展开控制在 5 条以内」同口径 */
    private static final int FALLBACK_MAX_POINTS = 5;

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
                () -> loadFromDbOrGenerate(question, promptVersion, null));
    }

    /**
     * 流式读讲解。回源逻辑与非流式完全共用，只在两处不同：
     * <ol>
     *   <li>真的要生成时改调 provider.stream，模型出一点就往前推一点；</li>
     *   <li>命中缓存 / 库里已有结果时，把同一份正文按同一个切块器回放，前端不用区分两种节奏。</li>
     * </ol>
     * 客户端中途断开也不会省掉这次生成 —— 段落发不出去但生成本身照常跑完并落库，
     * 因为额度已经花了， abort 只会让下一个人再花一遍。
     */
    @Override
    public QuestionAiAnalysisVO streamExplain(Question question, Consumer<String> onChunk) {
        ThrowUtils.throwIf(question == null || question.getId() == null, ErrorCode.PARAMS_ERROR, "题目不能为空");
        String promptVersion = aiPromptFactory.promptVersion();
        String key = RedisConstant.getQuestionExplainRedisKey(question.getId(), promptVersion);
        // 回源里只要吐过段落就不用再回放；命中缓存时 loader 根本不会执行，这个标记也就不会被置上
        AtomicBoolean chunked = new AtomicBoolean(false);
        Consumer<String> markAndSend = chunk -> {
            chunked.set(true);
            onChunk.accept(chunk);
        };
        QuestionAiAnalysisVO vo = multiLevelCache.get(key, QuestionAiAnalysisVO.class,
                aiProperties.getExplainCacheTtlSeconds(),
                () -> loadFromDbOrGenerate(question, promptVersion, markAndSend));
        if (vo != null && !chunked.get()) {
            AiStreamChunker.forEach(vo.getContent(), onChunk);
        }
        return vo;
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
     * 静态题解：把题目自带的参考答案和解析拼成讲解视图，供熔断降级使用。
     * provider 明确写 fallback —— 降级内容也必须能看出来路，不能伪装成模型输出。
     * <p>
     * 骨架和提示词约定的三节保持一致（一句话结论 / 要点展开 / 面试追问方向）：
     * 用户在两种情况下看到同一个结构。但「追问」不能凭空造，降级时如实写清楚这一节没有，
     * 而不是偷偷省掉——省掉会让用户以为模型这次就是只写两节。
     */
    @Override
    public QuestionAiAnalysisVO buildStaticAnswer(Question question) {
        List<String> sentences = splitAnswerSentences(question.getAnswer(), question.getAnswerAnalysis());
        StringBuilder builder = new StringBuilder("## 一句话结论\n");
        if (sentences.isEmpty()) {
            builder.append("这道题暂时没有可用题解，请稍后再试。\n\n");
        } else {
            builder.append(sentences.get(0)).append("\n\n## 要点展开\n");
            if (sentences.size() == 1) {
                builder.append("- （题解只有一句，拆不出更多要点）\n");
            } else {
                sentences.stream().skip(1).limit(FALLBACK_MAX_POINTS)
                        .forEach(sentence -> builder.append("- ").append(sentence).append("\n"));
            }
            builder.append("\n");
        }
        builder.append("## 面试追问方向\n").append("（降级内容来自题库自带题解，不含追问）\n\n");
        builder.append("> AI 讲解上游太慢已被熔断，以上是题库自带的题解。");

        QuestionAiAnalysisVO vo = new QuestionAiAnalysisVO();
        vo.setQuestionId(question.getId());
        vo.setPromptVersion(aiProperties.getPromptVersion());
        vo.setProvider(FALLBACK_PROVIDER);
        vo.setModelCode("question.answer");
        vo.setContent(builder.toString());
        // 降级不花钱，但也不能报 0 之后被当成「模型免费」：token 留空，成本一栏显示不出来
        vo.setInputTokens(null);
        vo.setOutputTokens(null);
        vo.setCostMs(0L);
        return vo;
    }

    /**
     * 题解是按句写的散文，降级时要拆成条目才符合「要点展开」的结构。
     * 只做切分，不做改写也不补内容：少于 8 个字符的片段多是「答：」「解析：」这类引导词，
     * 当要点没有信息量，直接丢。首句留给「一句话结论」，所以最多取 1 + 5 句。
     */
    private List<String> splitAnswerSentences(String answer, String answerAnalysis) {
        String joined = StrUtil.blankToDefault(answer, "") + "\n" + StrUtil.blankToDefault(answerAnalysis, "");
        List<String> sentences = new ArrayList<>();
        for (String part : joined.split("(?<=[。！？；;])|\n+")) {
            String sentence = part.trim();
            if (sentence.length() >= 8) {
                sentences.add(sentence);
            }
            if (sentences.size() > FALLBACK_MAX_POINTS) {
                break;
            }
        }
        return sentences;
    }

    /**
     * 数据库有当前版本的结果就直接用，没有才真的生成一次并落库。
     * onChunk 为 null 表示非流式读；不为 null 时，已有结果按块回放、新生成按块外推。
     */
    QuestionAiAnalysisVO loadFromDbOrGenerate(Question question, String promptVersion, Consumer<String> onChunk) {
        QuestionAiAnalysis existing = queryByQuestionAndVersion(question.getId(), promptVersion);
        if (existing != null) {
            QuestionAiAnalysisVO cachedVo = QuestionAiAnalysisVO.objToVo(existing);
            if (onChunk != null) {
                AiStreamChunker.forEach(cachedVo.getContent(), onChunk);
            }
            return cachedVo;
        }
        long start = System.currentTimeMillis();
        AiPrompt prompt = aiPromptFactory.build(question);
        // 非流式等整段返回；流式边出边推，返回的是聚合好的完整结果
        AiReply reply = onChunk == null ? aiProvider.complete(prompt) : aiProvider.stream(prompt, onChunk);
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
            // 后到的直接复用已落库的结果，不留两份账。
            // 流式路径下此刻段落已经推给客户端了，不再补发：真实模型两次输出本就不同，
            // 重推只会把前端正文打乱，下一位读者拿到的才是库里这份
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

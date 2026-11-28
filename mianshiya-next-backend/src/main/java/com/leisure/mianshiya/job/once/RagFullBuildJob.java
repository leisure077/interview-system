package com.leisure.mianshiya.job.once;

import com.leisure.mianshiya.agent.rag.RagIndexService;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.entity.Question;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;

/**
 * RAG 全量构建：遍历题库，切片 + 向量化 + 写 ES。
 * <p>
 * 用配置开关控制：{@code AI_RAG_FULL_BUILD_ON_START=true} 时随应用启动执行一次，
 * 首次部署或切换 embedding 模型时用；平时关闭，题目增量由 MQ 同步。
 * <p>
 * <b>幂等可恢复</b>：ES 中已有该题目切片的跳过（切换 provider / 维度时索引会先删除，
 * 不会有脏数据）。1654 题全量构建约需 30~60 分钟（受 embedding API 限速），
 * 中途进程退出后再次启动可从断点续跑，不会重复计费已完成的题目。
 */
@Component
@ConditionalOnProperty(prefix = "mianshiya.ai.rag", name = "full-build-on-start", havingValue = "true")
@Slf4j
public class RagFullBuildJob implements CommandLineRunner {

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private RagIndexService ragIndexService;

    @Override
    public void run(String... args) {
        List<Question> questions = questionMapper.selectList(null);
        log.info("RAG 全量构建开始：题目 {} 道（已索引的题目将跳过，支持断点续跑）", questions.size());
        long totalChunks = 0;
        int skipped = 0;
        int failed = 0;
        int done = 0;
        for (Question question : questions) {
            try {
                if (ragIndexService.hasChunks(question.getId())) {
                    skipped++;
                    continue;
                }
                totalChunks += ragIndexService.rebuild(question.getId(), question);
            } catch (Throwable e) {
                // 单题失败不中断全量构建：记录后继续，最后汇总
                failed++;
                log.warn("题目 {} 构建失败（跳过继续）：{}", question.getId(), e.getMessage());
            }
            done++;
            if (done % 100 == 0) {
                log.info("RAG 全量构建进度：{}/{}，新切片 {} 块，跳过 {} 题，失败 {} 题",
                        done, questions.size(), totalChunks, skipped, failed);
            }
        }
        log.info("RAG 全量构建完成：题目 {} 道（新构建 {}，跳过 {}，失败 {}），新切片 {} 块，索引 {}",
                questions.size(), done, skipped, failed, totalChunks, ragIndexService.indexName());
    }
}

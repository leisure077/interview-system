package com.leisure.mianshiya.job.cycle;

import cn.hutool.core.collection.CollUtil;
import com.leisure.mianshiya.esdao.QuestionEsDao;
import com.leisure.mianshiya.mapper.EsSyncWatermarkMapper;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.EsSyncWatermark;
import com.leisure.mianshiya.model.entity.Question;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 增量同步题目到 es（水位线驱动）
 *
 * @TableName es_sync_watermark
 */
// todo 取消注释开启任务
//@Component
@Slf4j
public class IncSyncQuestionToEs {

    @Resource
    private QuestionMapper questionMapper;

    @Resource
    private QuestionEsDao questionEsDao;

    @Resource
    private EsSyncWatermarkMapper esSyncWatermarkMapper;

    /**
     * 水位线任务名
     */
    private static final String JOB_NAME = "incSyncQuestionToEs";

    /**
     * 每批同步入 ES 的题目数
     */
    private static final int BATCH_SIZE = 500;

    /**
     * 只同步 NOW() 之前 5 秒的数据，给长事务留出提交时间，避免其 updateTime 落在水位线之后却被漏掉
     */
    private static final long SYNC_LAG_SECONDS = 5;

    /**
     * 单次调度最多处理的批次，积压数据靠水位线在下一轮续跑，不占死调度线程
     */
    private static final int MAX_BATCHES_PER_RUN = 20;

    /**
     * 每分钟执行一次
     */
    @Scheduled(fixedRate = 60 * 1000)
    public void run() {
        esSyncWatermarkMapper.insertIfAbsent(JOB_NAME, SYNC_LAG_SECONDS);
        EsSyncWatermark watermark = esSyncWatermarkMapper.selectById(JOB_NAME);
        Date wmTime = watermark.getWatermarkTime();
        Long wmId = watermark.getWatermarkId();
        for (int i = 0; i < MAX_BATCHES_PER_RUN; i++) {
            List<Question> questionList = questionMapper.listQuestionAfterWatermark(wmTime, wmId, SYNC_LAG_SECONDS, BATCH_SIZE);
            if (CollUtil.isEmpty(questionList)) {
                return;
            }
            List<QuestionEsDTO> questionEsDTOList = questionList.stream()
                    .map(QuestionEsDTO::objToDto)
                    .collect(Collectors.toList());
            // 写 ES 失败则异常上抛、水位线不动，下一轮整批重放（ES 按 id 覆盖，重放幂等）
            questionEsDao.saveAll(questionEsDTOList);
            Question last = questionList.get(questionList.size() - 1);
            wmTime = last.getUpdateTime();
            wmId = last.getId();
            esSyncWatermarkMapper.advanceWatermark(JOB_NAME, wmTime, wmId);
            log.info("IncSyncQuestionToEs batch {} synced, total {}, watermark {}_{}",
                    i + 1, questionList.size(), wmTime, wmId);
            if (questionList.size() < BATCH_SIZE) {
                return;
            }
        }
        log.warn("IncSyncQuestionToEs hit max batches {}, backlog will continue next tick", MAX_BATCHES_PER_RUN);
    }
}

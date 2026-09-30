package com.leisure.mianshiya.mapper;

import com.leisure.mianshiya.model.entity.EsSyncWatermark;
import com.leisure.mianshiya.model.entity.Question;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ES 同步水位线测试
 */
@SpringBootTest
class EsSyncWatermarkMapperTest {

    @Resource
    private EsSyncWatermarkMapper esSyncWatermarkMapper;

    @Resource
    private QuestionMapper questionMapper;

    private static final String JOB_NAME = "testWatermarkJob";

    private static final long LAG_SECONDS = 5;

    @Test
    void watermarkDrivenKeysetScan() {
        try {
            // 1. 初始化幂等：首次插入 1 行，重复调用不再覆盖
            Assertions.assertEquals(1, esSyncWatermarkMapper.insertIfAbsent(JOB_NAME, LAG_SECONDS));
            Assertions.assertEquals(0, esSyncWatermarkMapper.insertIfAbsent(JOB_NAME, LAG_SECONDS));
            EsSyncWatermark watermark = esSyncWatermarkMapper.selectById(JOB_NAME);
            Assertions.assertNotNull(watermark);
            Assertions.assertEquals(0, watermark.getWatermarkId().longValue());

            // 2. 把水位线拨回纪元，模拟全量补数（真实任务的水位线只从存量位点出发）
            EsSyncWatermark rewind = new EsSyncWatermark();
            rewind.setJobName(JOB_NAME);
            rewind.setWatermarkTime(new Date(0));
            rewind.setWatermarkId(0L);
            Assertions.assertEquals(1, esSyncWatermarkMapper.updateById(rewind));

            // 3. 从很久以前扫第一页
            Date wmTime = new Date(0);
            Long wmId = 0L;
            List<Question> firstPage = questionMapper.listQuestionAfterWatermark(wmTime, wmId, LAG_SECONDS, 2);
            Assertions.assertEquals(2, firstPage.size());

            // 4. 按末位推进水位线，取剩余全部；分页结果必须无重叠且并集等于全量
            Question lastOfFirstPage = firstPage.get(firstPage.size() - 1);
            Assertions.assertEquals(1, esSyncWatermarkMapper.advanceWatermark(JOB_NAME,
                    lastOfFirstPage.getUpdateTime(), lastOfFirstPage.getId()));
            List<Question> rest = questionMapper.listQuestionAfterWatermark(
                    lastOfFirstPage.getUpdateTime(), lastOfFirstPage.getId(), LAG_SECONDS, 1000);

            Set<Long> pagedIds = new HashSet<>();
            firstPage.forEach(question -> pagedIds.add(question.getId()));
            rest.forEach(question -> pagedIds.add(question.getId()));
            List<Question> all = questionMapper.listQuestionAfterWatermark(new Date(0), 0L, LAG_SECONDS, 1000);
            Assertions.assertEquals(all.size(), pagedIds.size(), "分页出现重叠或漏取");
            Assertions.assertEquals(all.size(),
                    firstPage.size() + rest.size(), "分页总数与全量不一致");

            // 5. CAS：更旧的水位线不允许写入
            Assertions.assertEquals(0, esSyncWatermarkMapper.advanceWatermark(JOB_NAME, new Date(0), 0L));
            EsSyncWatermark afterRewind = esSyncWatermarkMapper.selectById(JOB_NAME);
            Assertions.assertEquals(lastOfFirstPage.getUpdateTime(), afterRewind.getWatermarkTime());
        } finally {
            esSyncWatermarkMapper.deleteById(JOB_NAME);
        }
    }
}

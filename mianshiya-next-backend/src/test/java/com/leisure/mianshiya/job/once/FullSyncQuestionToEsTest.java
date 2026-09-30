package com.leisure.mianshiya.job.once;

import com.leisure.mianshiya.esdao.QuestionEsDao;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.service.QuestionService;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import javax.annotation.Resource;
import java.util.List;

/**
 * 存量题目全量同步到 ES
 */
@SpringBootTest
@Slf4j
public class FullSyncQuestionToEsTest {

    @Resource
    private QuestionService questionService;

    @Resource
    private QuestionEsDao questionEsDao;

    @Resource
    private ElasticsearchRestTemplate elasticsearchRestTemplate;

    @Test
    void fullSyncLoadsEveryQuestion() {
        FullSyncQuestionToEs job = new FullSyncQuestionToEs();
        ReflectionTestUtils.setField(job, "questionService", questionService);
        ReflectionTestUtils.setField(job, "questionEsDao", questionEsDao);
        job.run();

        // saveAll 是异步刷新的 bulk 写入，统计前必须显式 refresh
        elasticsearchRestTemplate.indexOps(QuestionEsDTO.class).refresh();
        long dbTotal = questionService.count();
        long esTotal = questionEsDao.count();
        log.info("full sync done, mysql {} es {}", dbTotal, esTotal);
        Assertions.assertEquals(dbTotal, esTotal);

        // 抽查字段：tags 从 json 字符串转成了数组、标题与库内一致
        List<Question> sample = questionService.list();
        Question question = sample.get(0);
        QuestionEsDTO doc = questionEsDao.findById(question.getId()).orElseThrow();
        Assertions.assertEquals(question.getTitle(), doc.getTitle());
        Assertions.assertFalse(doc.getTags().isEmpty());
        Assertions.assertEquals(Integer.valueOf(0), doc.getIsDelete());
    }
}

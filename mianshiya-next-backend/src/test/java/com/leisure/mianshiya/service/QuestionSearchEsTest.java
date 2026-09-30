package com.leisure.mianshiya.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.leisure.mianshiya.model.dto.question.QuestionQueryRequest;
import com.leisure.mianshiya.model.entity.Question;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 题目搜索走 ES 的行为测试，并与数据库路径做结果对齐
 */
@SpringBootTest
public class QuestionSearchEsTest {

    @Resource
    private QuestionService questionService;

    private QuestionQueryRequest newRequest() {
        QuestionQueryRequest request = new QuestionQueryRequest();
        request.setCurrent(1);
        request.setPageSize(50);
        return request;
    }

    @Test
    void searchTextMatchesChineseKeywords() {
        QuestionQueryRequest request = newRequest();
        request.setSearchText("变量提升");
        Page<Question> page = questionService.searchFromEs(request);
        Assertions.assertTrue(page.getTotal() > 0, "中文关键词应能检索到题目");
        List<String> titles = page.getRecords().stream().map(Question::getTitle).collect(Collectors.toList());
        Assertions.assertTrue(titles.stream().anyMatch(title -> title.contains("变量提升")), titles.toString());
    }

    /**
     * IK 分词后按词召回。装 IK 前中文被切成单字、查询条件用 AND 要求词元同字段命中，
     * "Spring 事务" 这类跨概念的查询恒为 0 条
     */
    @Test
    void searchTextCombiningWordsStillRecalls() {
        QuestionQueryRequest request = newRequest();
        request.setSearchText("Spring 事务");
        Page<Question> page = questionService.searchFromEs(request);
        List<String> titles = page.getRecords().stream().map(Question::getTitle).collect(Collectors.toList());
        Assertions.assertTrue(page.getTotal() > 0, "跨概念关键词应能召回：" + titles);
        Assertions.assertTrue(titles.stream().anyMatch(title -> title.contains("事务")), titles.toString());
    }

    /**
     * 标题命中的权重高于正文命中，排序更相关
     */
    @Test
    void titleHitRanksAboveContentHit() {
        QuestionQueryRequest request = newRequest();
        request.setSearchText("React");
        Page<Question> page = questionService.searchFromEs(request);
        Assertions.assertTrue(page.getTotal() > 0);
        Assertions.assertTrue(page.getRecords().get(0).getTitle().contains("React"),
                page.getRecords().stream().map(Question::getTitle).collect(Collectors.toList()).toString());
    }

    /**
     * 罕见词必须收窄结果，不能像单字切分那样把整库捞出来
     */
    @Test
    void rareKeywordNarrowsResult() {
        QuestionQueryRequest request = newRequest();
        request.setSearchText("闭包");
        Page<Question> page = questionService.searchFromEs(request);
        Assertions.assertTrue(page.getTotal() > 0 && page.getTotal() <= 3,
                "罕见词应收窄到少数题目："
                        + page.getRecords().stream().map(Question::getTitle).collect(Collectors.toList()));
    }

    @Test
    void tagFilterIsExactMatch() {
        QuestionQueryRequest request = newRequest();
        request.setTags(Collections.singletonList("CSS"));
        Page<Question> page = questionService.searchFromEs(request);
        Assertions.assertTrue(page.getTotal() > 0);
        page.getRecords().forEach(question ->
                Assertions.assertTrue(question.getTags().contains("CSS"), question.getTitle()));
        // 未知标签必须查空，而不是被静默忽略后返回全量（旧实现用 text 字段做 term 匹配就会漏成全集）
        QuestionQueryRequest unknownTagRequest = newRequest();
        unknownTagRequest.setTags(Collections.singletonList("不存在标签XYZ"));
        Assertions.assertEquals(0, questionService.searchFromEs(unknownTagRequest).getTotal());
    }

    @Test
    void priorityFilterTakesEffect() {
        QuestionQueryRequest request = newRequest();
        request.setPriority(1);
        Page<Question> page = questionService.searchFromEs(request);
        Assertions.assertTrue(page.getTotal() > 0);
        page.getRecords().forEach(question -> Assertions.assertEquals(Integer.valueOf(1), question.getPriority()));
        Assertions.assertTrue(page.getTotal() < questionService.count(), "priority 过滤必须生效");
    }

    @Test
    void questionBankFilterMatchesMysqlPath() {
        QuestionQueryRequest request = newRequest();
        request.setQuestionBankId(2L);
        Page<Question> esPage = questionService.searchFromEs(request);
        Page<Question> mysqlPage = questionService.listQuestionByPage(request);
        Assertions.assertTrue(esPage.getTotal() > 0);
        Assertions.assertEquals(mysqlPage.getTotal(), esPage.getTotal());
    }

    @Test
    void esAndMysqlAgreeOnTagAndPriorityFilter() {
        QuestionQueryRequest tagRequest = newRequest();
        tagRequest.setTags(Collections.singletonList("CSS"));
        Assertions.assertEquals(questionService.listQuestionByPage(tagRequest).getTotal(),
                questionService.searchFromEs(tagRequest).getTotal(), "标签过滤两条路径结果一致");

        QuestionQueryRequest priorityRequest = newRequest();
        priorityRequest.setPriority(3);
        Assertions.assertEquals(questionService.listQuestionByPage(priorityRequest).getTotal(),
                questionService.searchFromEs(priorityRequest).getTotal(), "难度过滤两条路径结果一致");
    }

    @Test
    void sortFieldCreateTimeDesc() {
        QuestionQueryRequest request = newRequest();
        request.setSortField("createTime");
        request.setSortOrder("descend");
        Page<Question> page = questionService.searchFromEs(request);
        List<Date> createTimeList = page.getRecords().stream()
                .map(Question::getCreateTime)
                .collect(Collectors.toList());
        Assertions.assertTrue(createTimeList.size() > 1);
        for (int i = 1; i < createTimeList.size(); i++) {
            Assertions.assertFalse(createTimeList.get(i).after(createTimeList.get(i - 1)), "必须按创建时间倒序");
        }
    }
}

package com.leisure.mianshiya.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.leisure.mianshiya.model.dto.question.QuestionQueryRequest;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.model.vo.QuestionVO;

import javax.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 题目服务
 *
 *
 */
public interface QuestionService extends IService<Question> {

    /**
     * 校验数据
     *
     * @param question
     * @param add      对创建的数据进行校验
     */
    void validQuestion(Question question, boolean add);

    /**
     * 获取查询条件
     *
     * @param questionQueryRequest
     * @return
     */
    QueryWrapper<Question> getQueryWrapper(QuestionQueryRequest questionQueryRequest);

    /**
     * 获取题目封装
     *
     * @param question
     * @param request
     * @return
     */
    QuestionVO getQuestionVO(Question question, HttpServletRequest request);

    /**
     * 分页获取题目封装
     *
     * @param questionPage
     * @param request
     * @return
     */
    Page<QuestionVO> getQuestionVOPage(Page<Question> questionPage, HttpServletRequest request);

    /**
     * 分页获取题目列表
     *
     * @param questionQueryRequest
     * @return
     */
    Page<Question> listQuestionByPage(QuestionQueryRequest questionQueryRequest);

    /**
     * 从 ES 查询题目
     *
     * @param questionQueryRequest
     * @return
     */
    Page<Question> searchFromEs(QuestionQueryRequest questionQueryRequest);

    /**
     * 批量删除题目
     *
     * @param questionIdList
     */

    void batchDeleteQuestions(List<Long> questionIdList);

    /**
     * 读题目详情，优先命中多级缓存（本地 + Redis）
     *
     * @param questionId
     * @return 题目不存在时返回 null
     */
    Question getQuestionWithCache(Long questionId);

    /**
     * 题目变更后作废缓存：题目详情本身，以及所有引用了这道题的题库详情
     * （题库详情会带出题目列表，标题/难度改了列表就是脏的）
     *
     * @param questionId
     */
    void invalidateQuestionCache(Long questionId);

    /**
     * 获取全部题目标签（去重、按出现频率降序），供标签筛选下拉使用
     *
     * @return 标签列表
     */
    List<String> listAllTags();
}

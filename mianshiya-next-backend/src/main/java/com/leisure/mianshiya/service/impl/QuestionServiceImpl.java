package com.leisure.mianshiya.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leisure.mianshiya.cache.BankDetailCache;
import com.leisure.mianshiya.cache.MultiLevelCache;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.constant.CommonConstant;
import com.leisure.mianshiya.constant.RedisConstant;
import com.leisure.mianshiya.exception.ThrowUtils;
import com.leisure.mianshiya.mapper.QuestionMapper;
import com.leisure.mianshiya.model.dto.question.QuestionEsDTO;
import com.leisure.mianshiya.model.dto.question.QuestionQueryRequest;
import com.leisure.mianshiya.model.entity.Question;
import com.leisure.mianshiya.model.entity.QuestionBankQuestion;
import com.leisure.mianshiya.model.entity.User;
import com.leisure.mianshiya.model.vo.QuestionVO;
import com.leisure.mianshiya.model.vo.UserVO;
import com.leisure.mianshiya.service.QuestionBankQuestionService;
import com.leisure.mianshiya.service.QuestionAiAnalysisService;
import com.leisure.mianshiya.service.QuestionFilterService;
import com.leisure.mianshiya.service.QuestionService;
import com.leisure.mianshiya.service.UserService;
import com.leisure.mianshiya.utils.SqlUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.elasticsearch.index.query.BoolQueryBuilder;
import org.elasticsearch.index.query.QueryBuilders;
import org.elasticsearch.search.sort.SortBuilder;
import org.elasticsearch.search.sort.SortBuilders;
import org.elasticsearch.search.sort.SortOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.query.NativeSearchQuery;
import org.springframework.data.elasticsearch.core.query.NativeSearchQueryBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 题目服务实现
 *
 *
 */
@Service
@Slf4j
public class QuestionServiceImpl extends ServiceImpl<QuestionMapper, Question> implements QuestionService {

    @Resource
    private UserService userService;

    @Resource
    private QuestionBankQuestionService questionBankQuestionService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ElasticsearchRestTemplate elasticsearchRestTemplate;

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;

    @Resource
    private MultiLevelCache multiLevelCache;

    @Resource
    private BankDetailCache bankDetailCache;

    @Resource
    private QuestionAiAnalysisService questionAiAnalysisService;

    @Resource
    private QuestionFilterService questionFilterService;

    /**
     * 题目详情缓存过期时间（秒），只是兜底，正常失效走写后事件清除
     */
    private static final long QUESTION_CACHE_TTL_SECONDS = 600;

    /**
     * 校验数据
     *
     * @param question
     * @param add      对创建的数据进行校验
     */
    @Override
    public void validQuestion(Question question, boolean add) {
        ThrowUtils.throwIf(question == null, ErrorCode.PARAMS_ERROR);
        // todo 从对象中取值
        String title = question.getTitle();
        String content = question.getContent();
        // 创建数据时，参数不能为空
        if (add) {
            // todo 补充校验规则
            ThrowUtils.throwIf(StringUtils.isBlank(title), ErrorCode.PARAMS_ERROR);
        }
        // 修改数据时，有参数则校验
        // todo 补充校验规则
        if (StringUtils.isNotBlank(title)) {
            ThrowUtils.throwIf(title.length() > 80, ErrorCode.PARAMS_ERROR, "标题过长");
        }
        if (StringUtils.isNotBlank(content)) {
            ThrowUtils.throwIf(content.length() > 10240, ErrorCode.PARAMS_ERROR, "内容过长");
        }
        Integer priority = question.getPriority();
        if (priority != null) {
            ThrowUtils.throwIf(priority < 0 || priority > 3, ErrorCode.PARAMS_ERROR, "优先级值不合法");
        }
    }

    /**
     * 获取查询条件
     *
     * @param questionQueryRequest
     * @return
     */
    @Override
    public QueryWrapper<Question> getQueryWrapper(QuestionQueryRequest questionQueryRequest) {
        QueryWrapper<Question> queryWrapper = new QueryWrapper<>();
        if (questionQueryRequest == null) {
            return queryWrapper;
        }
        // todo 从对象中取值
        Long id = questionQueryRequest.getId();
        Long notId = questionQueryRequest.getNotId();
        String title = questionQueryRequest.getTitle();
        String content = questionQueryRequest.getContent();
        String searchText = questionQueryRequest.getSearchText();
        String sortField = questionQueryRequest.getSortField();
        String sortOrder = questionQueryRequest.getSortOrder();
        List<String> tagList = questionQueryRequest.getTags();
        String typeKey = questionQueryRequest.getTypeKey();
        String jobKey = questionQueryRequest.getJobKey();
        List<String> typeKeys = questionQueryRequest.getTypeKeys();
        List<String> jobKeys = questionQueryRequest.getJobKeys();
        Long userId = questionQueryRequest.getUserId();
        String answer = questionQueryRequest.getAnswer();
        Integer priority = questionQueryRequest.getPriority();
        // todo 补充需要的查询条件
        // 从多字段中搜索
        if (StringUtils.isNotBlank(searchText)) {
            // 需要拼接查询条件
            queryWrapper.and(qw -> qw.like("title", searchText).or().like("content", searchText));
        }
        // 模糊查询
        queryWrapper.like(StringUtils.isNotBlank(title), "title", title);
        queryWrapper.like(StringUtils.isNotBlank(content), "content", content);
        queryWrapper.like(StringUtils.isNotBlank(answer), "answer", answer);
        // JSON 数组查询：标签多选取并集（命中任一选中标签即算选中，不要求全部符合）
        applyTagOrGroup(queryWrapper, tagList);
        // 做题类型 / 岗位：key 解析为标签集合，组内 OR，组间 AND（单选 key 与多选 keys 合并）
        applyTagOrGroup(queryWrapper, mergeTagGroups(questionFilterService::resolveTypeTags, typeKey, typeKeys));
        applyTagOrGroup(queryWrapper, mergeTagGroups(questionFilterService::resolveJobTags, jobKey, jobKeys));
        // 精确查询
        queryWrapper.ne(ObjectUtils.isNotEmpty(notId), "id", notId);
        queryWrapper.eq(ObjectUtils.isNotEmpty(id), "id", id);
        queryWrapper.eq(ObjectUtils.isNotEmpty(userId), "userId", userId);
        queryWrapper.eq(ObjectUtils.isNotEmpty(priority), "priority", priority);
        // 排序规则
        queryWrapper.orderBy(SqlUtils.validSortField(sortField),
                sortOrder.equals(CommonConstant.SORT_ORDER_ASC),
                sortField);
        return queryWrapper;
    }

    /**
     * 标签组查询：组内任一标签命中的 OR 条件，空集合不追加条件
     */
    private void applyTagOrGroup(QueryWrapper<Question> queryWrapper, List<String> tags) {
        if (CollUtil.isEmpty(tags)) {
            return;
        }
        queryWrapper.and(inner -> {
            for (int i = 0; i < tags.size(); i++) {
                if (i > 0) {
                    inner.or();
                }
                inner.like("tags", "\"" + tags.get(i) + "\"");
            }
        });
    }

    /**
     * 合并单选 key 与多选 keys 解析出的标签（去重，保持顺序）
     */
    private List<String> mergeTagGroups(java.util.function.Function<String, List<String>> resolver,
                                        String singleKey, List<String> keys) {
        Set<String> merged = new LinkedHashSet<>();
        if (StringUtils.isNotBlank(singleKey)) {
            merged.addAll(resolver.apply(singleKey));
        }
        if (CollUtil.isNotEmpty(keys)) {
            for (String key : keys) {
                merged.addAll(resolver.apply(key));
            }
        }
        return new ArrayList<>(merged);
    }

    /**
     * 获取题目封装
     *
     * @param question
     * @param request
     * @return
     */
    @Override
    public QuestionVO getQuestionVO(Question question, HttpServletRequest request) {
        // 对象转封装类
        QuestionVO questionVO = QuestionVO.objToVo(question);

        // todo 可以根据需要为封装对象补充值，不需要的内容可以删除
        // region 可选
        // 1. 关联查询用户信息
        Long userId = question.getUserId();
        User user = null;
        if (userId != null && userId > 0) {
            user = userService.getById(userId);
        }
        UserVO userVO = userService.getUserVO(user);
        questionVO.setUser(userVO);
        // endregion
        return questionVO;
    }

    /**
     * 分页获取题目封装
     *
     * @param questionPage
     * @param request
     * @return
     */
    @Override
    public Page<QuestionVO> getQuestionVOPage(Page<Question> questionPage, HttpServletRequest request) {
        List<Question> questionList = questionPage.getRecords();
        Page<QuestionVO> questionVOPage = new Page<>(questionPage.getCurrent(), questionPage.getSize(), questionPage.getTotal());
        if (CollUtil.isEmpty(questionList)) {
            return questionVOPage;
        }
        // 对象列表 => 封装对象列表
        List<QuestionVO> questionVOList = questionList.stream().map(question -> {
            return QuestionVO.objToVo(question);
        }).collect(Collectors.toList());

        // todo 可以根据需要为封装对象补充值，不需要的内容可以删除
        // region 可选
        // 1. 关联查询用户信息
        Set<Long> userIdSet = questionList.stream().map(Question::getUserId).collect(Collectors.toSet());
        Map<Long, List<User>> userIdUserListMap = userService.listByIds(userIdSet).stream()
                .collect(Collectors.groupingBy(User::getId));
        // 填充信息
        questionVOList.forEach(questionVO -> {
            Long userId = questionVO.getUserId();
            User user = null;
            if (userIdUserListMap.containsKey(userId)) {
                user = userIdUserListMap.get(userId).get(0);
            }
            questionVO.setUser(userService.getUserVO(user));
        });
        // endregion

        questionVOPage.setRecords(questionVOList);
        return questionVOPage;
    }

    /**
     * 分页获取题目列表
     *
     * @param questionQueryRequest
     * @return
     */
    public Page<Question> listQuestionByPage(QuestionQueryRequest questionQueryRequest) {
        long current = questionQueryRequest.getCurrent();
        long size = questionQueryRequest.getPageSize();
        // 题目表的查询条件
        QueryWrapper<Question> queryWrapper = this.getQueryWrapper(questionQueryRequest);
        // 根据题库查询题目列表接口
        Long questionBankId = questionQueryRequest.getQuestionBankId();
        if (questionBankId != null) {
            Set<Long> questionIdSet = listQuestionIdSetByBankId(questionBankId);
            if (CollUtil.isNotEmpty(questionIdSet)) {
                // 复用原有题目表的查询条件
                queryWrapper.in("id", questionIdSet);
            } else {
                // 题库为空，则返回空列表
                return new Page<>(current, size, 0);
            }
        }
        // 查询数据库
        Page<Question> questionPage = this.page(new Page<>(current, size), queryWrapper);
        return questionPage;
    }

    /**
     * 查询题库内的题目 id 集合
     *
     * @param questionBankId
     * @return
     */
    private Set<Long> listQuestionIdSetByBankId(long questionBankId) {
        LambdaQueryWrapper<QuestionBankQuestion> lambdaQueryWrapper = Wrappers.lambdaQuery(QuestionBankQuestion.class)
                .select(QuestionBankQuestion::getQuestionId)
                .eq(QuestionBankQuestion::getQuestionBankId, questionBankId);
        return questionBankQuestionService.list(lambdaQueryWrapper).stream()
                .map(QuestionBankQuestion::getQuestionId)
                .collect(Collectors.toSet());
    }

    /**
     * 从 ES 查询题目
     *
     * @param questionQueryRequest
     * @return
     */
    @Override
    public Page<Question> searchFromEs(QuestionQueryRequest questionQueryRequest) {
        // 获取参数
        Long id = questionQueryRequest.getId();
        Long notId = questionQueryRequest.getNotId();
        String searchText = questionQueryRequest.getSearchText();
        List<String> tags = questionQueryRequest.getTags();
        Long questionBankId = questionQueryRequest.getQuestionBankId();
        Long userId = questionQueryRequest.getUserId();
        Integer priority = questionQueryRequest.getPriority();
        // 注意，ES 的起始页为 0
        int current = questionQueryRequest.getCurrent() - 1;
        int pageSize = questionQueryRequest.getPageSize();
        String sortField = questionQueryRequest.getSortField();
        String sortOrder = questionQueryRequest.getSortOrder();

        // 构造查询条件
        BoolQueryBuilder boolQueryBuilder = QueryBuilders.boolQuery();
        // 过滤
        boolQueryBuilder.filter(QueryBuilders.termQuery("isDelete", 0));
        if (id != null) {
            boolQueryBuilder.filter(QueryBuilders.termQuery("id", id));
        }
        if (notId != null) {
            boolQueryBuilder.mustNot(QueryBuilders.termQuery("id", notId));
        }
        if (userId != null) {
            boolQueryBuilder.filter(QueryBuilders.termQuery("userId", userId));
        }
        if (priority != null) {
            boolQueryBuilder.filter(QueryBuilders.termQuery("priority", priority));
        }
        // ES 文档里没有题库关系（多对多），先用关系表换出题目 id 再 terms 过滤
        if (questionBankId != null) {
            Set<Long> questionIdSet = listQuestionIdSetByBankId(questionBankId);
            if (CollUtil.isEmpty(questionIdSet)) {
                return new Page<>(questionQueryRequest.getCurrent(), pageSize, 0);
            }
            boolQueryBuilder.filter(QueryBuilders.termsQuery("id", questionIdSet));
        }
        // 标签多选取并集：命中任一选中标签即召回（与 DB 查询语义保持一致）
        // tags 是 text 类型，term 查的是分词后的词元（会被小写化），
        // 必须用 .keyword 子字段做精确匹配
        if (CollUtil.isNotEmpty(tags)) {
            boolQueryBuilder.filter(QueryBuilders.termsQuery("tags.keyword", tags));
        }
        // 按关键词检索
        if (StringUtils.isNotBlank(searchText)) {
            // 任一词条命中即召回，相关度由 BM25 决定（罕见词权重高、"如何""保证"这类常见词权重低），
            // 命中在标题上的更可信所以加权。这里不能用 operator(AND)：它要求全部词条落在同一个字段里，
            // "Spring 事务""线程池" 这类查询实测会被压成 0 条。
            boolQueryBuilder.should(QueryBuilders.matchQuery("title", searchText).boost(2f));
            boolQueryBuilder.should(QueryBuilders.matchQuery("content", searchText));
            boolQueryBuilder.should(QueryBuilders.matchQuery("answer", searchText));
            boolQueryBuilder.minimumShouldMatch(1);
        }
        // 单字段检索：数据库路径用的是 like，ES 里等价的是短语匹配（词元必须连续且顺序一致）
        String title = questionQueryRequest.getTitle();
        String content = questionQueryRequest.getContent();
        String answer = questionQueryRequest.getAnswer();
        if (StringUtils.isNotBlank(title)) {
            boolQueryBuilder.must(QueryBuilders.matchPhraseQuery("title", title).boost(2f));
        }
        if (StringUtils.isNotBlank(content)) {
            boolQueryBuilder.must(QueryBuilders.matchPhraseQuery("content", content));
        }
        if (StringUtils.isNotBlank(answer)) {
            boolQueryBuilder.must(QueryBuilders.matchPhraseQuery("answer", answer));
        }
        // 排序：显式传了排序字段就按字段排，否则先按相关度、同分再按创建时间倒序
        List<SortBuilder<?>> sortBuilders = new ArrayList<>();
        if (StringUtils.isNotBlank(sortField)) {
            sortBuilders.add(SortBuilders.fieldSort(sortField)
                    .order(CommonConstant.SORT_ORDER_ASC.equals(sortOrder) ? SortOrder.ASC : SortOrder.DESC));
        } else {
            sortBuilders.add(SortBuilders.scoreSort().order(SortOrder.DESC));
            sortBuilders.add(SortBuilders.fieldSort("createTime").order(SortOrder.DESC));
        }
        // 分页
        PageRequest pageRequest = PageRequest.of(current, pageSize);
        // 构造查询
        NativeSearchQuery searchQuery = new NativeSearchQueryBuilder()
                .withQuery(boolQueryBuilder)
                .withPageable(pageRequest)
                .withSorts(sortBuilders)
                .build();
        if (elasticsearchRestTemplate == null) {
            // ES 未部署时降级到 MySQL LIKE 搜索：保证核心搜索链路不因为 ES 挂了而彻底不可用
            return listQuestionByPage(questionQueryRequest);
        }
        SearchHits<QuestionEsDTO> searchHits = elasticsearchRestTemplate.search(searchQuery, QuestionEsDTO.class);
        // 复用 MySQL / MyBatis Plus 的分页对象，封装返回结果
        Page<Question> page = new Page<>();
        page.setCurrent(questionQueryRequest.getCurrent());
        page.setSize(pageSize);
        page.setTotal(searchHits.getTotalHits());
        List<Question> resourceList = new ArrayList<>();
        if (searchHits.hasSearchHits()) {
            List<SearchHit<QuestionEsDTO>> searchHitList = searchHits.getSearchHits();
            for (SearchHit<QuestionEsDTO> questionEsDTOSearchHit : searchHitList) {
                resourceList.add(QuestionEsDTO.dtoToObj(questionEsDTOSearchHit.getContent()));
            }
        }
        page.setRecords(resourceList);
        return page;
    }

    /**
     * 批量删除题目
     *
     * @param questionIdList
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchDeleteQuestions(List<Long> questionIdList) {
        ThrowUtils.throwIf(CollUtil.isEmpty(questionIdList), ErrorCode.PARAMS_ERROR, "要删除的题目列表不能为空");
        for (Long questionId : questionIdList) {
            boolean result = this.removeById(questionId);
            ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "删除题目失败");
            // 移除题目题库关系
            // 构造查询
            LambdaQueryWrapper<QuestionBankQuestion> lambdaQueryWrapper = Wrappers.lambdaQuery(QuestionBankQuestion.class)
                    .eq(QuestionBankQuestion::getQuestionId, questionId);
            result = questionBankQuestionService.remove(lambdaQueryWrapper);
            ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "删除题目题库关联失败");
            applicationEventPublisher.publishEvent(questionId);
        }
    }

    /**
     * 读题目详情，优先命中多级缓存
     *
     * @param questionId
     * @return
     */
    @Override
    public Question getQuestionWithCache(Long questionId) {
        String key = RedisConstant.getQuestionDetailRedisKey(questionId);
        return multiLevelCache.get(key, Question.class, QUESTION_CACHE_TTL_SECONDS, () -> this.getById(questionId));
    }

    /**
     * 作废题目详情缓存、所有引用了这道题的题库详情缓存，以及这道题已生成的 AI 讲解
     *
     * @param questionId
     */
    @Override
    public void invalidateQuestionCache(Long questionId) {
        multiLevelCache.evict(RedisConstant.getQuestionDetailRedisKey(questionId));
        if (questionId == null) {
            return;
        }
        // 题库详情会带出题目列表，标题/难度变了列表就是旧的
        LambdaQueryWrapper<QuestionBankQuestion> wrapper = Wrappers.lambdaQuery(QuestionBankQuestion.class)
                .select(QuestionBankQuestion::getQuestionBankId)
                .eq(QuestionBankQuestion::getQuestionId, questionId);
        questionBankQuestionService.list(wrapper).stream()
                .map(QuestionBankQuestion::getQuestionBankId)
                .distinct()
                .forEach(bankDetailCache::refresh);
        // AI 讲解是拿旧题面生成的派生内容，题面一改它就是错的，必须一起作废
        questionAiAnalysisService.invalidate(questionId);
    }

    /**
     * 全部标签：遍历 tags 字段去重，并按出现频率降序，供筛选下拉展示
     */
    @Override
    public List<String> listAllTags() {
        List<Question> questions = this.list(Wrappers.<Question>query().select("tags"));
        Map<String, Long> counter = new HashMap<>();
        for (Question question : questions) {
            if (StringUtils.isBlank(question.getTags())) {
                continue;
            }
            try {
                List<String> tags = JSONUtil.toList(question.getTags(), String.class);
                for (String tag : tags) {
                    String normalized = StringUtils.trimToNull(tag);
                    if (normalized != null) {
                        counter.merge(normalized, 1L, Long::sum);
                    }
                }
            } catch (Exception e) {
                log.warn("解析题目标签失败，questionId={}", question.getId());
            }
        }
        return counter.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());
    }

}







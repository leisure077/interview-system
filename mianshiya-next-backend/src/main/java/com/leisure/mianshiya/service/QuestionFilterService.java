package com.leisure.mianshiya.service;

import com.leisure.mianshiya.config.QuestionFilterProperties;
import com.leisure.mianshiya.model.vo.QuestionFilterVO;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 题目筛选映射服务：把「做题类型 / 岗位」的 key 解析为标签集合。
 * <p>
 * 映射表只存在于配置 {@link QuestionFilterProperties}，此处不硬编码任何分类。
 */
@Service
public class QuestionFilterService {

    @Resource
    private QuestionFilterProperties properties;

    /**
     * 对外暴露的筛选选项（只含 key / label，不回传 tags）
     */
    public QuestionFilterVO getFilterOptions() {
        QuestionFilterVO vo = new QuestionFilterVO();
        vo.setTypes(toOptions(properties.getTypes()));
        vo.setJobs(toOptions(properties.getJobs()));
        return vo;
    }

    public List<QuestionFilterProperties.FilterOption> getTypes() {
        return properties.getTypes();
    }

    public List<QuestionFilterProperties.FilterOption> getJobs() {
        return properties.getJobs();
    }

    public List<String> resolveTypeTags(String typeKey) {
        return resolve(properties.getTypes(), typeKey);
    }

    public List<String> resolveJobTags(String jobKey) {
        return resolve(properties.getJobs(), jobKey);
    }

    /**
     * 所有分类用到的标签并集，供内容白名单派生使用（不另维护第二份列表）
     */
    public Set<String> getAllowedTags() {
        Set<String> tags = new LinkedHashSet<>();
        collectTags(properties.getTypes(), tags);
        collectTags(properties.getJobs(), tags);
        return tags;
    }

    private void collectTags(List<QuestionFilterProperties.FilterOption> options, Set<String> target) {
        if (options == null) {
            return;
        }
        for (QuestionFilterProperties.FilterOption option : options) {
            if (option.getTags() != null) {
                target.addAll(option.getTags());
            }
        }
    }

    private List<String> resolve(List<QuestionFilterProperties.FilterOption> options, String key) {
        if (StringUtils.isBlank(key) || options == null) {
            return Collections.emptyList();
        }
        for (QuestionFilterProperties.FilterOption option : options) {
            if (key.equals(option.getKey())) {
                return option.getTags() == null ? Collections.emptyList() : option.getTags();
            }
        }
        return Collections.emptyList();
    }

    private List<QuestionFilterVO.Option> toOptions(List<QuestionFilterProperties.FilterOption> options) {
        List<QuestionFilterVO.Option> result = new ArrayList<>();
        if (options == null) {
            return result;
        }
        for (QuestionFilterProperties.FilterOption option : options) {
            QuestionFilterVO.Option item = new QuestionFilterVO.Option();
            item.setKey(option.getKey());
            item.setLabel(option.getLabel());
            item.setDeprecated(option.isDeprecated());
            result.add(item);
        }
        return result;
    }
}

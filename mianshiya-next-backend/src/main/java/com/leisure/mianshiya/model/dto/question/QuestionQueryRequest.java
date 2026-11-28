package com.leisure.mianshiya.model.dto.question;

import com.leisure.mianshiya.common.PageRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.util.List;

/**
 * 查询题目请求
 *
 *
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class QuestionQueryRequest extends PageRequest implements Serializable {

    /**
     * id
     */
    private Long id;

    /**
     * id
     */
    private Long notId;

    /**
     * 搜索词
     */
    private String searchText;

    /**
     * 标题
     */
    private String title;

    /**
     * 内容
     */
    private String content;

    /**
     * 标签列表
     */
    private List<String> tags;

    /**
     * 做题类型 key（对应 question.filter.types[].key，由后端解析为 tags）
     */
    private String typeKey;

    /**
     * 做题类型 key 列表（多选，组内 OR）
     */
    private List<String> typeKeys;

    /**
     * 岗位 key（对应 question.filter.jobs[].key，由后端解析为 tags）
     */
    private String jobKey;

    /**
     * 岗位 key 列表（多选，组内 OR）
     */
    private List<String> jobKeys;

    /**
     * 推荐答案
     */
    private String answer;

    /**
     * 题库 id
     */
    private Long questionBankId;

    /**
     * 创建用户 id
     */
    private Long userId;

    /**
     * 优先级（0-未设置；1-简单；2-中等；3-困难）
     */
    private Integer priority;

    private static final long serialVersionUID = 1L;
}
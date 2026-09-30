package com.leisure.mianshiya.model.vo;

import com.leisure.mianshiya.model.entity.UserQuestionPractice;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;
import java.util.Date;

/**
 * 用户题目练习记录视图
 */
@Data
public class UserQuestionPracticeVO implements Serializable {

    /**
     * id
     */
    private Long id;

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 题目 id
     */
    private Long questionId;

    /**
     * 状态（0-未开始；1-进行中；2-已完成）
     */
    private Integer status;

    /**
     * 掌握程度（0-未设置；1-不熟悉；2-熟悉；3-掌握）
     */
    private Integer masteryLevel;

    /**
     * 花费时间（秒）
     */
    private Integer timeSpent;

    /**
     * 提交次数
     */
    private Integer submitCount;

    /**
     * 最近练习时间
     */
    private Date lastPracticeTime;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 关联题目信息
     */
    private QuestionVO question;

    /**
     * 对象转封装类
     */
    public static UserQuestionPracticeVO objToVo(UserQuestionPractice practice) {
        if (practice == null) {
            return null;
        }
        UserQuestionPracticeVO vo = new UserQuestionPracticeVO();
        BeanUtils.copyProperties(practice, vo);
        return vo;
    }

    /**
     * 封装类转对象
     */
    public static UserQuestionPractice voToObj(UserQuestionPracticeVO vo) {
        if (vo == null) {
            return null;
        }
        UserQuestionPractice practice = new UserQuestionPractice();
        BeanUtils.copyProperties(vo, practice);
        return practice;
    }
}

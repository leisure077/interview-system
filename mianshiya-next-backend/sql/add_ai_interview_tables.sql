-- 增量迁移：AI 模拟面试（方案 A：分体式语音壳 / 文本链路先行）
-- 仅新增表，不改动存量表。面试过程状态由 ai_session.configJson 中的
-- InterviewPlan + 会话消息数推导（确定性状态机），这里只持久化最终评分报告。

create table if not exists ai_interview_report
(
    id           bigint auto_increment comment 'id' primary key,
    sessionId    varchar(64)                        not null comment '面试会话 id（ai_session.id）',
    userId       bigint                             not null comment '用户 id',
    position     varchar(128)                       null comment '面试岗位',
    questionIds  varchar(512)                       null comment '面试题目 id 列表（json 数组）',
    questionCount int         default 0            not null comment '题目数量',
    score        int                                null comment '综合分（0-100，从报告解析，允许为空）',
    reportContent mediumtext                        null comment '面试评估报告（Markdown）',
    provider     varchar(32)                        null comment '生成方（mock/ark 等）',
    modelCode    varchar(64)                        null comment '模型编码',
    promptVersion varchar(16)                       null comment '提示词版本',
    inputTokens  int          default 0             not null comment '生成报告输入 token',
    outputTokens int          default 0             not null comment '生成报告输出 token',
    createTime   datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime     default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    UNIQUE KEY uk_sessionId (sessionId),
    index idx_userId (userId)
) comment 'AI 面试评估报告' collate = utf8mb4_unicode_ci;

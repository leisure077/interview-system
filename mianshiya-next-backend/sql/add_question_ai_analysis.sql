-- 增量迁移：题目 AI 讲解（模型层可替换，当前默认走本地 mock provider）
-- 一份题目在同一提示词版本下只存一条结果，重复生成靠唯一键兜住
create table if not exists question_ai_analysis
(
    id            bigint                             not null comment 'id' primary key,
    questionId    bigint                             not null comment '题目 id',
    promptVersion varchar(16)                        not null comment '提示词版本，改版即视为另一份结果',
    provider      varchar(32)                        not null comment '生成方（mock / ark 等）',
    modelCode     varchar(64)                        not null comment '模型编码，用于追溯是哪版模型生成的',
    content       mediumtext                         not null comment '生成的讲解正文（Markdown）',
    inputTokens   int      default 0                 not null comment '输入 token 数（mock provider 为估算值）',
    outputTokens  int      default 0                 not null comment '输出 token 数（mock provider 为估算值）',
    costMs        bigint   default 0                 not null comment '生成耗时（毫秒）',
    createTime    datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime    datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    UNIQUE KEY uk_question_prompt (questionId, promptVersion),
    index idx_questionId (questionId)
) comment '题目 AI 讲解' collate = utf8mb4_unicode_ci;

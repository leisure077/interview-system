# 数据库初始化


-- 创建库
create database if not exists mianshiya;

-- 切换库
use mianshiya;

-- 用户表
create table if not exists user
(
    id           bigint auto_increment comment 'id' primary key,
    userAccount  varchar(256)                           not null comment '账号',
    userPassword varchar(512)                           not null comment '密码',
    unionId      varchar(256)                           null comment '微信开放平台id',
    mpOpenId     varchar(256)                           null comment '公众号openId',
    userName     varchar(256)                           null comment '用户昵称',
    userAvatar   varchar(1024)                          null comment '用户头像',
    userProfile  varchar(512)                           null comment '用户简介',
    userRole     varchar(256) default 'user'            not null comment '用户角色：user/admin/ban',
    editTime     datetime     default CURRENT_TIMESTAMP not null comment '编辑时间',
    createTime   datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime     default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete     tinyint      default 0                 not null comment '是否删除',
    index idx_unionId (unionId)
) comment '用户' collate = utf8mb4_unicode_ci;

-- 题库表
create table if not exists question_bank
(
    id          bigint auto_increment comment 'id' primary key,
    title       varchar(256)                       null comment '标题',
    description text                               null comment '描述',
    picture     varchar(2048)                      null comment '图片',
    userId      bigint                             not null comment '创建用户 id',
    editTime    datetime default CURRENT_TIMESTAMP not null comment '编辑时间',
    createTime  datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime  datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete    tinyint  default 0                 not null comment '是否删除',
    index idx_title (title)
) comment '题库' collate = utf8mb4_unicode_ci;

-- 题目表
create table if not exists question
(
    id              bigint auto_increment comment 'id' primary key,
    title           varchar(256)                       null comment '标题',
    content         text                               null comment '内容',
    tags            varchar(1024)                      null comment '标签列表（json 数组）',
    answer          text                               null comment '推荐答案',
    priority        int      default 0                 not null comment '优先级（0-未设置；1-简单；2-中等；3-困难）',
    answerAnalysis  text                               null comment '答案解析',
    userId          bigint                             not null comment '创建用户 id',
    editTime        datetime default CURRENT_TIMESTAMP not null comment '编辑时间',
    createTime      datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime      datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete        tinyint  default 0                 not null comment '是否删除',
    index idx_title (title),
    index idx_userId (userId),
    index idx_updateTime (updateTime)
) comment '题目' collate = utf8mb4_unicode_ci;

-- 题库题目表（硬删除）
create table if not exists question_bank_question
(
    id             bigint auto_increment comment 'id' primary key,
    questionBankId bigint                             not null comment '题库 id',
    questionId     bigint                             not null comment '题目 id',
    userId         bigint                             not null comment '创建用户 id',
    createTime     datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime     datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    UNIQUE (questionBankId, questionId)
) comment '题库题目' collate = utf8mb4_unicode_ci;

-- 用户题目练习记录表
create table if not exists user_question_practice
(
    id               bigint                             not null comment 'id' primary key,
    userId           bigint                             not null comment '用户 id',
    questionId       bigint                             not null comment '题目 id',
    status           int      default 0                 not null comment '状态（0-未开始；1-进行中；2-已完成）',
    masteryLevel     int      default 0                 not null comment '掌握程度（0-未设置；1-不熟悉；2-熟悉；3-掌握）',
    timeSpent        int      default 0                 not null comment '花费时间（秒）',
    submitCount      int      default 0                 not null comment '提交次数',
    lastPracticeTime datetime                           null comment '最近练习时间',
    createTime       datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime       datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    UNIQUE KEY uk_user_question (userId, questionId),
    index idx_userId (userId),
    index idx_questionId (questionId)
) comment '用户题目练习记录' collate = utf8mb4_unicode_ci;

-- ES 同步水位线表（增量同步任务按 (updateTime, id) 位点续跑，替代固定时间窗口扫表）
create table if not exists es_sync_watermark
(
    jobName       varchar(64)                         not null comment '同步任务名' primary key,
    watermarkTime datetime default CURRENT_TIMESTAMP  not null comment '已同步到的最大 updateTime',
    watermarkId   bigint   default 0                  not null comment 'watermarkTime 相同的记录中已同步到的最大 id',
    createTime    datetime default CURRENT_TIMESTAMP  not null comment '创建时间',
    updateTime    datetime default CURRENT_TIMESTAMP  not null on update CURRENT_TIMESTAMP comment '更新时间'
) comment 'ES 同步水位线' collate = utf8mb4_unicode_ci;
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

-- 增量迁移：AI 题解陪练（Harness 会话持久化）
-- 会话 / 消息 / 步骤 / 陪练记录四张表，均为新增表，不改动存量表

-- Agent 会话
create table if not exists ai_session
(
    id                varchar(64)                        not null comment '会话 id' primary key,
    userId            bigint                             not null comment '用户 id',
    type              varchar(32)                        not null comment '会话类型：SOLVE/INTERVIEW/CHAT',
    questionId        bigint                             null comment '关联题目 id（陪练/面试题）',
    state             varchar(32)  default 'CREATED'     not null comment '会话状态',
    title             varchar(256)                       null comment '会话标题',
    hintLevel         int          default 0             not null comment '提示级别：0 只提示 ~ 3 直接看讲解',
    provider          varchar(32)                        null comment '生成方（mock/ark 等）',
    modelCode         varchar(64)                        null comment '模型编码',
    promptVersion     varchar(16)                        null comment '提示词版本',
    configJson        text                               null comment '会话配置快照（json：面试计划/简历等）',
    totalInputTokens  int          default 0             not null comment '累计输入 token',
    totalOutputTokens int          default 0             not null comment '累计输出 token',
    messageCount      int          default 0             not null comment '消息条数',
    stepCount         int          default 0             not null comment '最近一轮执行步数',
    lastMessageAt     datetime                           null comment '最近消息时间',
    lastError         varchar(2048)                      null comment '最近一次失败原因',
    createTime        datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime        datetime     default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete          tinyint      default 0             not null comment '是否删除',
    index idx_user_type_update (userId, type, updateTime),
    index idx_questionId (questionId)
) comment 'AI 会话' collate = utf8mb4_unicode_ci;

-- 会话消息（seq 在会话内单调递增，作为幂等与回放顺序）
create table if not exists ai_message
(
    id          bigint auto_increment comment 'id' primary key,
    sessionId   varchar(64)                         not null comment '会话 id',
    seq         int                                 not null comment '会话内顺序号',
    role        varchar(16)                         not null comment 'USER/ASSISTANT/SYSTEM/TOOL',
    content     mediumtext                          null comment '消息正文',
    toolCalls   json                                null comment 'assistant 请求的工具调用列表',
    toolCallId  varchar(64)                         null comment 'tool 消息对应的调用 id',
    name        varchar(64)                         null comment 'tool 消息的工具名',
    tokens      int                                 null comment '该条消息 token 数',
    clientMsgId varchar(64)                         null comment '客户端消息 id（幂等）',
    status      varchar(16) default 'DONE'          not null comment '消息状态：STREAMING/DONE/FAILED',
    createTime  datetime    default CURRENT_TIMESTAMP not null comment '创建时间',
    UNIQUE KEY uk_session_seq (sessionId, seq),
    UNIQUE KEY uk_session_client (sessionId, clientMsgId),
    index idx_sessionId (sessionId)
) comment 'AI 会话消息' collate = utf8mb4_unicode_ci;

-- 会话执行步骤（模型输出 / 工具调用 / 工具结果），用于时间线与排障
create table if not exists ai_step
(
    id         bigint auto_increment comment 'id' primary key,
    sessionId  varchar(64)                        not null comment '会话 id',
    seq        int                                not null comment '步骤序号',
    kind       varchar(16)                        not null comment 'MODEL/TOOL_CALL/TOOL_RESULT',
    toolName   varchar(64)                        null comment '工具名',
    content    text                               null comment '步骤内容摘要',
    costMs     bigint       default 0             not null comment '耗时（毫秒）',
    createTime datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    UNIQUE KEY uk_session_seq (sessionId, seq),
    index idx_sessionId (sessionId)
) comment 'AI 会话步骤' collate = utf8mb4_unicode_ci;

-- 陪练结果记录（会话维度唯一）
create table if not exists ai_solve_record
(
    id          bigint auto_increment comment 'id' primary key,
    sessionId   varchar(64)                        not null comment '会话 id',
    userId      bigint                             not null comment '用户 id',
    questionId  bigint                             null comment '题目 id',
    hintLevel   int          default 0             not null comment '结束时的提示级别',
    solved      tinyint      default 0             not null comment '是否解决',
    hintCount   int          default 0             not null comment '提示次数',
    timeSpentMs bigint       default 0             not null comment '陪练耗时（毫秒）',
    aiReview    mediumtext                         null comment 'AI 陪练小结',
    createTime  datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime  datetime     default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    UNIQUE KEY uk_sessionId (sessionId),
    index idx_userId (userId),
    index idx_questionId (questionId)
) comment 'AI 陪练记录' collate = utf8mb4_unicode_ci;

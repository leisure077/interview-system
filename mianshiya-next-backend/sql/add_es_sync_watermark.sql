-- 增量迁移：ES 增量同步改为水位线驱动
-- 1) 水位线表
create table if not exists es_sync_watermark
(
    jobName       varchar(64)                        not null comment '同步任务名' primary key,
    watermarkTime datetime default CURRENT_TIMESTAMP not null comment '已同步到的最大 updateTime',
    watermarkId   bigint   default 0                 not null comment 'watermarkTime 相同的记录中已同步到的最大 id',
    createTime    datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime    datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间'
) comment 'ES 同步水位线' collate = utf8mb4_unicode_ci;

-- 2) 水位线查询按 (updateTime, id) 做 keyset 分页，需要 updateTime 索引
--    已存在同名索引时该语句会报错，可跳过
alter table question add index idx_updateTime (updateTime);

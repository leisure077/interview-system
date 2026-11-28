-- 长会话压缩（P1 第 6 项）：ai_session 新增早期历史摘要列。
-- MySQL 8.0 的 ALTER TABLE 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断保证幂等。
set @col_exists := (
    select count(*) from information_schema.columns
    where table_schema = database() and table_name = 'ai_session' and column_name = 'historySummary'
);
set @ddl := if(@col_exists = 0,
               'alter table ai_session add column historySummary text null comment ''早期历史摘要 json {"upTo":覆盖消息数,"text":摘要}'' after configJson',
               'select ''historySummary already exists''');
prepare stmt from @ddl;
execute stmt;
deallocate prepare stmt;

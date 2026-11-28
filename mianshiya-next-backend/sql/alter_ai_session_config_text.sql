-- 简历扩展：面试计划要带候选人简历正文快照，configJson 从 varchar(2048) 扩到 text。
-- MODIFY COLUMN 本身幂等，重复执行无副作用。
alter table ai_session
    modify column configJson text null comment '会话配置快照（json：面试计划/简历等）';

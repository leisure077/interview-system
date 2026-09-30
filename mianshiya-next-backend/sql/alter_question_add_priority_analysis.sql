-- 增量迁移：题目表新增优先级和答案解析字段
ALTER TABLE question ADD COLUMN priority int DEFAULT 0 NOT NULL COMMENT '优先级（0-未设置；1-简单；2-中等；3-困难） AFTER answer;
ALTER TABLE question ADD COLUMN answerAnalysis text NULL COMMENT '答案解析' AFTER priority;

-- 压测造数：往 mianshiya 库灌 5000 道题目并均摊到 20 个题库（每库 250 道），
-- 让「题库详情 / 题目详情」这两个读接口真的压得出数据库瓶颈（只有 79 道题时数据库根本不是瓶颈）。
--
-- id 固定落在保留段 991000001 ~ 991005000：
--   - 题目 id 由雪花算法生成（当前 AUTO_INCREMENT 已经在 2.1e18），这个区间远低于它，
--     所以显式插入不会推进自增计数器，也不可能与业务数据撞号；
--   - 清理只需按区间 delete，见 sql/perf_seed_cleanup.sql。
-- 脚本可重复执行：先删同区间旧数据再插入。
--
-- 用法：mysql -h127.0.0.1 -P3308 -uroot -p123456 < sql/perf_seed.sql

use mianshiya;

SET NAMES utf8mb4;
-- 递归 CTE 默认最多 1000 层，生成 5000 行必须放开
SET cte_max_recursion_depth = 6000;

delete from question_bank_question where questionId between 991000001 and 991005000;
delete from question where id between 991000001 and 991005000;

insert into question (id, title, content, tags, answer, priority, answerAnalysis, userId)
with recursive seq (n) as (
    select 1
    union all
    select n + 1 from seq where n < 5000
), t as (
    select n,
           ELT(1 + (n % 20),
               'Java 线程池', 'JVM 垃圾回收', 'Spring 事务传播', 'MySQL 索引失效', 'Redis 持久化',
               'Redis 分布式锁', '消息队列削峰', 'ES 倒排索引', '分库分表路由', 'CAP 与一致性',
               'HTTP 缓存策略', 'CSS 盒模型', 'Vue 响应式原理', 'React Fiber', '算法快速排序',
               'LRU 缓存设计', 'Linux IO 多路复用', 'Docker 网络模型', 'K8s 调度流程', '设计模式责任链') as topic,
           ELT(1 + (n % 20),
               'Java', 'Java', 'Java', '数据库', 'Redis',
               'Redis', '消息队列', '搜索', '数据库', '架构',
               '网络', '前端', '前端', '前端', '算法',
               '算法', 'Linux', '容器', '容器', '设计模式') as tag
    from seq
)
select 991000000 + n,
       concat(topic, ' · 压测样题', n),
       concat('请解释', topic, '的核心机制，并说明它在高并发场景下要做哪些取舍，给出一个线上案例。'),
       concat('["', tag, '","压测数据"]'),
       concat(topic, '：答题模板 —— 先给定义与适用场景，再拆原理链路（数据结构 / 关键流程 / 一致性保障），最后补一个线上量化收益。'),
       1 + (n % 3),
       concat('压测造数，仅用于多级缓存与限流的对照压测，不代表正式题解质量。主题：', topic, '。'),
       1
from t;

insert into question_bank_question (questionBankId, questionId, userId)
with recursive seq (n) as (
    select 1
    union all
    select n + 1 from seq where n < 5000
)
select 1 + (n % 20), 991000000 + n, 1
from seq;

-- 造数结果：题目 5000 条、每个题库 250 条；单条正文长度对齐线上均值（约 400 字节）
select count(*)                                  as seeded_questions,
       round(avg(length(content) + length(answer) + length(answerAnalysis))) as avg_body_bytes
from question
where id between 991000001 and 991005000;

select questionBankId, count(*) as linked
from question_bank_question
where questionId between 991000001 and 991005000
group by questionBankId
order by questionBankId;

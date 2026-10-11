-- 清理压测造数：删掉 sql/perf_seed.sql 灌进 mianshiya 库的 5000 道题及其题库关联。
--
-- 只按保留段 991000001 ~ 991005000 删除，正式题目（雪花 id，量级 2.1e18）不受影响；
-- 这段 id 远低于当前 AUTO_INCREMENT，删除也不会把自增计数器带偏，无需额外修补。
-- 顺带清掉缓存，避免旧 key 继续被读到。
--
-- 用法：mysql -h127.0.0.1 -P3308 -uroot -p123456 < sql/perf_seed_cleanup.sql
--      redis-cli -n 1 --scan --pattern 'question*' | xargs -n 50 redis-cli -n 1 del

use mianshiya;

delete from question_bank_question where questionId between 991000001 and 991005000;
delete from question where id between 991000001 and 991005000;

select count(*) as left_seeded_questions from question where id between 991000001 and 991005000;
select count(*) as questions, (select count(*) from question_bank_question) as links from question where isDelete = 0;

-- 压测期间为拿 /api/cache/stats 的登录态注册的管理员账号（走 /api/user/register 再手动提权），一并删掉
delete from user where userAccount = 'perfadmin01';

#!/usr/bin/env bash
# 读路径压测：一轮 = 清缓存 → 记录基线 → 跑 JMeter → 汇总指标 → 追加到 results/per_label.csv
#
# 用法：./run_perf.sh <场景> <线程数> <时长秒> <构建标签>
#   场景：bank（题库详情，走两级缓存）| mixed（题库详情 + 题目详情 + ES 搜索混合）
#         missing（不存在的题库 id，测空值占位）| flow（题目分页，测 Sentinel 热点参数限流）
#   构建标签：写进结果里的自定义名，用来区分被测的是哪个构建（如 cache-on / cache-off）
#
# 前置条件：后端已在 8101 起来、stdout 重定向到 $BACKEND_LOG、MySQL/Redis 就绪、
#           已执行 sql/perf_seed.sql 造数、已注册 perfadmin01 并提权为 admin。
set -euo pipefail

scenario=${1:?场景必填: bank|mixed|missing|flow}
threads=${2:?线程数必填}
duration=${3:?时长必填（秒）}
tag=${4:?构建标签必填}

host=${HOST:-127.0.0.1}
port=${PORT:-8101}
base_url="http://${host}:${port}/api"
backend_log=${BACKEND_LOG:-/tmp/backend-perf.log}
jmeter_home=${JMETER_HOME:-/c/Users/16078/tools/apache-jmeter-5.6.3}
redis_host=${REDIS_HOST:-127.0.0.1}
redis_port=${REDIS_PORT:-6379}
redis_db=${REDIS_DB:-1}
# 本地缓存 L1 的 TTL 是 10s，等它自然过期才算"L1 全空"，不必重启应用
l1_wait=${L1_WAIT:-12}
perf_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
results_dir=${RESULTS_DIR:-${perf_dir}/results}
round_id="$(date +%Y%m%d-%H%M%S)-${tag}-${scenario}-${threads}"
mkdir -p "$results_dir"
jtl="${results_dir}/${round_id}.jtl"
cookie="${results_dir}/${round_id}.cookie"

jmeter_bin="${jmeter_home}/bin/jmeter"
[[ -x "$jmeter_bin" ]] || jmeter_bin=$(command -v jmeter) || {
  echo "找不到 JMeter，设置 JMETER_HOME 后重试（当前: ${jmeter_home}）" >&2; exit 1; }

# ---------- 场景 → JMeter 线程属性（未指定的组默认 0 线程，即不参与本轮） ----------
case "$scenario" in
  bank)    thread_props=(-JthreadsBankDetail="$threads") ;;
  mixed)   thread_props=(-JthreadsMixedBank="$threads" -JthreadsMixedQuestion="$threads" -JthreadsMixedSearch="$threads") ;;
  missing) thread_props=(-JthreadsMissingId="$threads") ;;
  flow)    thread_props=(-JthreadsFlowLimit="$threads") ;;
  *) echo "未知场景: $scenario" >&2; exit 1 ;;
esac

# ---------- 管理员登录，取多级缓存计数器用的 cookie ----------
# 基线构建（加多级缓存之前的 commit）没有 /cache/stats，取不到就把计数器留空，
# 用 RT / QPS / SQL 条数照样能对照，只是少了命中率这一列。
curl -s -c "$cookie" -H 'Content-Type: application/json' \
  -d '{"userAccount":"'"${PERF_ACCOUNT:-perfadmin01}"'","userPassword":"'"${PERF_PASSWORD:-perfpass123}"'"}' \
  "${base_url}/user/login" >/dev/null
stats_before=$(curl -s -b "$cookie" "${base_url}/cache/stats")
if [[ "$stats_before" == *'"code":0'* ]]; then
  printf '%s' "$stats_before" >"${results_dir}/${round_id}.stats-before.json"
else
  echo "提示：本轮拿不到 /cache/stats（基线构建无此接口），计数器列留空" >&2
fi

# 记录日志游标：本轮 SQL 条数 = 这一段新增输出里的 Preparing 行数
log_offset=$(wc -c <"$backend_log")

# ---------- 清缓存：Redis L2 直接删，L1 等 TTL 过期 ----------
redis-cli -h "$redis_host" -p "$redis_port" -n "$redis_db" --scan --pattern 'question*' \
  | xargs -r -n 200 redis-cli -h "$redis_host" -p "$redis_port" -n "$redis_db" del >/dev/null
sleep "$l1_wait"

echo ">>> ${round_id}：${threads} 线程 × ${duration}s，场景=${scenario}"
"$jmeter_bin" -n -t "${perf_dir}/mianshiya-loadtest.jmx" \
  "${thread_props[@]}" -Jhost="$host" -Jport="$port" \
  -Jduration="$duration" -JrampUp=5 \
  -Jjmeter.save.saveservice.responseMessage=true \
  -l "$jtl" -j "${results_dir}/${round_id}.jmeter.log" \
  | grep -E '^summary' || true

curl -s -b "$cookie" "${base_url}/cache/stats" >"${results_dir}/${round_id}.stats-after.json"
sql_count=$(tail -c "+$((log_offset + 1))" "$backend_log" | grep -c 'Preparing:' || true)

python "${perf_dir}/summarize.py" \
  --jtl "$jtl" --tag "$tag" --scenario "$scenario" --threads "$threads" \
  --duration "$duration" --round-id "$round_id" \
  --before "${results_dir}/${round_id}.stats-before.json" \
  --after "${results_dir}/${round_id}.stats-after.json" --sql-count "$sql_count" \
  --out "${results_dir}/per_label.csv"

#!/usr/bin/env bash
# 一键拉起整套开发环境。
#
# 本机现状（和 README 默认路径的差异）：
#   - 3308 上已经有原生 MySQL 8.0 服务（库 mianshiya 里 34 个题库 / 1656 题），
#     所以这里只起 redis / elasticsearch / rabbitmq，mysql 走宿主机服务，
#     application.yml 的默认端口 3308 正好对上，不用改配置；
#   - Maven 仓库、Sentinel 日志目录、SERVER__PORT 这三个坑由 start-backend.sh 处理。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "=== 1) 依赖容器 ==="
( cd "$ROOT" && docker-compose up -d redis elasticsearch rabbitmq )
( cd "$ROOT" && docker-compose ps )

echo "=== 2) 后端 ==="
bash "$ROOT/.scripts/start-backend.sh"

echo "=== 3) 前端 ==="
bash "$ROOT/.scripts/start-frontend.sh"

cat <<'EOF'

等待就绪后可自查：
  curl http://localhost:8101/api/questionBank/get/vo?id=1     # 后端
  curl -s http://127.0.0.1:9200/question/_count               # ES 索引文档数
  curl -o /dev/null -w "%{http_code}\n" http://localhost:3000 # 前端
EOF

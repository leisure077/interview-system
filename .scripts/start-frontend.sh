#!/usr/bin/env bash
# 启动前端（Next.js 生产模式，默认 http://localhost:3000）。
# 为什么不用 dev：Next 14 的 dev 服务会为 /bank/[id]、/question/[id] 这类动态段 fork
# getStaticPathsWorker 子进程算静态参数，本机该子进程稳定启动失败（Jest worker / EPIPE），
# 整个路由 500 且日志里没有子进程自己的堆栈。生产模式走按需渲染，不 fork 该 worker。
# 浏览器侧默认打 http://localhost:8101（src/libs/request.ts 里写死），不用配 .env。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FRONTEND="$ROOT/mianshiya-next-frontend"
NODE_EXE="${NODE_EXE:-C:/Users/16078/.workbuddy/binaries/node/versions/22.22.2/node.exe}"

if [ ! -d "$FRONTEND/node_modules" ]; then
  echo "[1/3] 安装前端依赖 ..."
  ( cd "$FRONTEND" && npm install )
fi

# 构建产物缺失时才 build：一次约 90s，源码改动后要手动重跑
if [ ! -f "$FRONTEND/.next/BUILD_ID" ]; then
  echo "[2/3] 构建生产产物（next build）..."
  ( cd "$FRONTEND" && NODE_OPTIONS="--max-old-space-size=2048" "$NODE_EXE" node_modules/next/dist/bin/next build )
else
  echo "[2/3] 已有构建产物，跳过 build（改了源码先 rm -rf .next）"
fi

echo "[3/3] 拉起 next start ..."
powershell.exe -NoProfile -Command "Start-Process -FilePath '$NODE_EXE' \
  -ArgumentList 'node_modules/next/dist/bin/next','start','-p','3000' \
  -WorkingDirectory '$(cygpath -w "$FRONTEND")' \
  -RedirectStandardOutput '$(cygpath -w "$ROOT/frontend-run.log")' \
  -RedirectStandardError '$(cygpath -w "$ROOT/frontend-run.err.log")' \
  -WindowStyle Hidden -PassThru | Select-Object -ExpandProperty Id"

echo "前端启动中，日志：frontend-run.log；就绪后访问 http://localhost:3000"

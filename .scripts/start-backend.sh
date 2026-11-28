#!/usr/bin/env bash
# 启动后端（本机开发用）。等价于 ./mvnw spring-boot:run，但要绕开本机三个坑：
#   1. 本机 MySQL 8.0 服务已占用 3308，所以 docker 里不再起 mysql，后端直连本机服务；
#   2. Maven 的 settings.xml 把 localRepository 指到 C:\app\develop\...，这里显式改用 ~/.m2；
#   3. 环境变量里有 SERVER__PORT=65010 和不可写的 Sentinel 日志目录，
#      由 .scripts/make_args.py 写进 args.txt 的 JVM 参数覆盖。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKEND="$ROOT/mianshiya-next-backend"
JAVA_EXE="${JAVA_EXE:-C:/Program Files/Java/jdk-11/bin/java.exe}"
MVN_HOME="${MVN_HOME:-C:/app/develop/apache-maven-3.9.8-bin/apache-maven-3.9.8}"
M2_REPO="${M2_REPO:-C:/Users/16078/.m2/repository}"
PY_EXE="${PY_EXE:-C:/Users/16078/.workbuddy/binaries/python/versions/3.13.12/python.exe}"

mvn() {
  "$JAVA_EXE" -classpath "$MVN_HOME/boot/plexus-classworlds-2.8.0.jar" \
    "-Dclassworlds.conf=$MVN_HOME/bin/m2.conf" "-Dmaven.home=$MVN_HOME" \
    -Dmaven.multiModuleProjectDirectory="$BACKEND" \
    org.codehaus.plexus.classworlds.launcher.Launcher -B -Dmaven.repo.local="$M2_REPO" "$@"
}

if [ ! -f "$BACKEND/cp.txt" ]; then
  echo "[1/3] 导出依赖 classpath ..."
  ( cd "$BACKEND" && mvn -q dependency:build-classpath -Dmdep.outputFile=cp.txt )
fi

echo "[2/3] 编译（增量）..."
( cd "$BACKEND" && mvn -q -DskipTests compile )

echo "[3/3] 生成启动参数并拉起进程 ..."
"$PY_EXE" "$ROOT/.scripts/make_args.py"

# 用 Start-Process 脱离当前 shell 的进程树，关掉终端也不会把后端带走
powershell.exe -NoProfile -Command "Start-Process -FilePath '$JAVA_EXE' -ArgumentList '@args.txt' \
  -WorkingDirectory '$(cygpath -w "$BACKEND")' \
  -RedirectStandardOutput '$(cygpath -w "$ROOT/backend-run.log")' \
  -RedirectStandardError '$(cygpath -w "$ROOT/backend-run.err.log")' \
  -WindowStyle Hidden -PassThru | Select-Object -ExpandProperty Id"

echo "后端启动中，日志：backend-run.log；接口就绪后访问 http://localhost:8101/api/doc.html"

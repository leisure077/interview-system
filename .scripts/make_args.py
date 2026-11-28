"""生成后端 java 启动的 @argfile（Java 9+ 支持 @file 传参，避开命令行长度与转义问题）。

用法：先由 start-backend.sh 调 mvn dependency:build-classpath 产出 cp.txt，
再执行本脚本生成 args.txt。
"""
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
BACKEND = ROOT / "mianshiya-next-backend"
LOGS = ROOT / ".logs" / "csp"

cp = (BACKEND / "cp.txt").read_text(encoding="utf-8").strip().replace("\\", "/")
LOGS.mkdir(parents=True, exist_ok=True)

lines = [
    # 本机环境里存在 SERVER__PORT=65010，会被 Spring 松散绑定成 server.port，
    # 用系统属性压过去（系统属性优先级高于环境变量）
    "-Dserver.port=8101",
    # Sentinel 默认写 ${user.home}/logs/csp，本机该目录不可写时启动会 NPE 在
    # DateFileLogHandler.publish（FileHandler 初始化失败后为 null）
    f"-Dcsp.sentinel.log.dir={LOGS.as_posix()}",
    "-cp",
    '"target/classes;' + cp + '"',
    "com.leisure.mianshiya.MainApplication",
]

out = BACKEND / "args.txt"
out.write_text("\n".join(lines), encoding="utf-8")
print(f"[ok] {out} ({out.stat().st_size} bytes)")

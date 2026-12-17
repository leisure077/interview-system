# setup-real-kps.ps1
# ====================
# 百炼真实 Key 启动脚本：把 DASHSCOPE_API_KEY / AI_API_KEY 映射到 Spring Boot 应用需要的 env 名，
# 然后启动应用（含 embedding 重建 + rerank ON + AI provider 真实模型）。
#
# 前提：DASHSCOPE_API_KEY 和 AI_API_KEY 必须已经在当前 PowerShell 进程的环境变量里。
#       不要在这个脚本里硬编码 key 值（gitignore 只挡 .env，不挡 .ps1，一旦入仓库就完）。
#
# 用法：
#   1) 在终端里手动设好 DASHSCOPE_API_KEY / AI_API_KEY（或从 profile 加载）
#      $env:DASHSCOPE_API_KEY = "sk-xxx"
#      $env:AI_API_KEY = "sk-yyy"
#   2) 确认 $env:AI_BASE_URL / $env:AI_MODEL 也在
#   3) 然后：powershell -ExecutionPolicy Bypass -File scripts\setup-real-kps.ps1

$ErrorActionPreference = "Stop"

# 0. 先决检查（不打 key 值，只看长度）
$required = @("DASHSCOPE_API_KEY", "AI_API_KEY")
foreach ($name in $required) {
    $v = [Environment]::GetEnvironmentVariable($name, "Process")
    if (-not $v) { $v = [Environment]::GetEnvironmentVariable($name, "User") }
    if (-not $v) { $v = [Environment]::GetEnvironmentVariable($name, "Machine") }
    if (-not $v -or $v.Length -lt 10) {
        Write-Host "❌ $name 没在进程/env 里（长度 < 10）。请先在当前终端 `$env:$name = 'sk-...'`" -ForegroundColor Red
        exit 1
    }
    Write-Host "✅ $name 已就绪 (len=$($v.Length))"
}

# 1. 设置 Spring Boot 应用需要的 env 映射
#    百炼 DashScope Key 同时给 embedding 和 rerank
$env:AI_EMBEDDING_PROVIDER   = "bailian"
$env:AI_EMBEDDING_API_KEY    = $env:DASHSCOPE_API_KEY
$env:AI_RERANK_ENABLED       = "true"
$env:AI_RERANK_PROVIDER      = "bailian"
$env:AI_RERANK_API_KEY       = $env:DASHSCOPE_API_KEY

#    用百炼 text-embedding-v3（默认 1024 维，和 ES 索引 dense_vector.dims 一致）
#    用 gte-rerank-v2（v1 在部分业务空间 key 下 AccessDenied）
$env:AI_EMBEDDING_MODEL      = "text-embedding-v3"
$env:AI_RERANK_MODEL         = "gte-rerank-v2"
$env:AI_RERANK_CANDIDATES    = "10"
$env:AI_RERANK_TIMEOUT       = "5"

#    AI Provider：你当前环境用的是通义 MaaS OpenAI 兼容端点（不是 Google Gemini，
#    所以不能 provider=gemini；等项目有 bailian provider 后改。先切回 mock 让 rerank/embedding 单独跑）
#    这里留空 — 先只测 RAG 三条线的真实 embedding + rerank + accuracy 模型版
#    AI accuracy 模型打分器后面扩

#    启动时全量重建索引（embedding provider 从 mock → bailian，向量空间不可比）
$env:AI_RAG_FULL_BUILD_ON_START = "true"

Write-Host ""
Write-Host "映射完毕:"
Write-Host "  AI_EMBEDDING_PROVIDER = $env:AI_EMBEDDING_PROVIDER"
Write-Host "  AI_RERANK_ENABLED     = $env:AI_RERANK_ENABLED"
Write-Host "  AI_RERANK_PROVIDER    = $env:AI_RERANK_PROVIDER"
Write-Host "  AI_RAG_FULL_BUILD_ON_START = $env:AI_RAG_FULL_BUILD_ON_START"
Write-Host ""
Write-Host "现在可以启动应用:"
Write-Host "  cd mianshiya-next-backend; .\mvnw.cmd spring-boot:run"
Write-Host ""
Write-Host "启动后:"
Write-Host "  1) 等 RagFullBuildJob 跑完 (题目 174 道, embedding API 限速下约 5-10 min)"
Write-Host "  2) curl /api/rag/debug/search 验证 rerank=true"
Write-Host "  3) python scripts\rag_eval.py --mode on --log startup_real.log"
Write-Host "  4) python scripts\rag_eval.py --mode compare"

# 一键拉起面试刷题平台本地开发环境
# 用法：
#   .\start-dev.ps1            核心模式（无 ES/RabbitMQ 也能启动），默认接真实 AI 模型
#   .\start-dev.ps1 -Full      尝试用 Docker 启动 ES/RabbitMQ，启用完整功能
#   .\start-dev.ps1 -MockAi    不接真实模型，用本地 mock（不需要 API Key）
#   .\start-dev.ps1 -Stop      只停止前端和后端
#   .\start-dev.ps1 -NoBrowser 启动后不自动打开浏览器
param(
    [switch]$Stop,
    [switch]$Full,
    [switch]$MockAi,
    [switch]$NoBrowser,
    [int]$FrontendPort = 3000,
    [int]$DbPort = 3308,
    [int]$RedisPort = 6379,
    # 阿里云百炼 API Key 的 CSV 路径，需含一行 apiKey,<你的key>；Key 只注入进程环境变量，绝不落盘
    [string]$ApiKeyCsv = "c:\Users\16078\Downloads\默认业务空间-apiKey-8489881.csv",
    [string]$AiModel = "qwen-plus",
    [string]$AiBaseUrl = "https://ws-9zdsmx8sl8gfyius.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/chat/completions"
)

$ErrorActionPreference = "Continue"
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

# 脚本位于 .scripts 下，上一级是项目根目录
$Root = Split-Path -Parent $PSScriptRoot
$Backend = Join-Path $Root "mianshiya-next-backend"
$Frontend = Join-Path $Root "mianshiya-next-frontend"
$LogDir = Join-Path $Root ".logs"
$BackendOut = Join-Path $LogDir "backend.out.log"
$BackendErr = Join-Path $LogDir "backend.err.log"
$FrontendOut = Join-Path $LogDir "frontend.out.log"
$FrontendErr = Join-Path $LogDir "frontend.err.log"

function Write-Step([string]$Message) { Write-Host "`n==> $Message" -ForegroundColor Cyan }
function Write-Ok([string]$Message) { Write-Host "  [OK] $Message" -ForegroundColor Green }
function Write-WarnInfo([string]$Message) { Write-Host "  [!!] $Message" -ForegroundColor Yellow }
function Write-ErrInfo([string]$Message) { Write-Host "  [XX] $Message" -ForegroundColor Red }

function Fail([string]$Message) {
    Write-ErrInfo $Message
    exit 1
}

# 快速检测端口是否可连接，避免 Test-NetConnection 在 Windows PowerShell 5 下过慢
function Test-Port([int]$Port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect("127.0.0.1", $Port, $null, $null)
        if (-not $async.AsyncWaitHandle.WaitOne(800)) { return $false }
        $client.EndConnect($async)
        return $true
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

# 只杀占用指定端口的进程，不动 MySQL / Redis
function Stop-Port([int]$Port) {
    $connections = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    if (-not $connections) { return }
    $owners = $connections | Select-Object -ExpandProperty OwningProcess -Unique
    foreach ($owner in $owners) {
        if ($owner -and $owner -ne $PID) {
            try {
                Stop-Process -Id $owner -Force -ErrorAction Stop
                Write-WarnInfo "已结束占用端口 $Port 的进程 $owner"
            } catch {
                Write-WarnInfo "无法结束端口 $Port 的进程 $owner，请手动关闭"
            }
        }
    }
}

function Wait-Port([int]$Port, [int]$TimeoutSeconds) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        if (Test-Port $Port) { return $true }
        Start-Sleep -Seconds 2
    }
    return $false
}

function Test-Docker {
    try {
        & docker info *> $null
        return ($LASTEXITCODE -eq 0)
    } catch {
        return $false
    }
}

# Docker Desktop 没启动时尝试拉起，最多等 3 分钟
function Ensure-Docker {
    if (Test-Docker) { return $true }
    $desktop = Join-Path $env:ProgramFiles "Docker\Docker\Docker Desktop.exe"
    if (Test-Path -LiteralPath $desktop) {
        Write-WarnInfo "Docker Desktop 未运行，正在尝试启动（可能需要几分钟）..."
        Start-Process -FilePath $desktop | Out-Null
        for ($i = 0; $i -lt 60; $i++) {
            Start-Sleep -Seconds 3
            if (Test-Docker) {
                Write-Ok "Docker Desktop 已就绪"
                return $true
            }
        }
    }
    return $false
}

function Invoke-Compose([string[]]$Services) {
    Push-Location $Root
    try {
        & docker compose version *> $null
        if ($LASTEXITCODE -eq 0) {
            & docker compose up -d @Services
        } else {
            & docker-compose up -d @Services
        }
        return $LASTEXITCODE
    } finally {
        Pop-Location
    }
}

function Start-HiddenProcess([string]$WorkDir, [string]$Command, [string]$OutLog, [string]$ErrLog) {
    return Start-Process -FilePath "cmd.exe" `
        -ArgumentList @("/c", $Command) `
        -WorkingDirectory $WorkDir `
        -RedirectStandardOutput $OutLog `
        -RedirectStandardError $ErrLog `
        -WindowStyle Hidden `
        -PassThru
}

function Show-Logs([string]$OutLog, [string]$ErrLog) {
    if (Test-Path -LiteralPath $OutLog) {
        Write-Host "--- $OutLog ---" -ForegroundColor DarkGray
        Get-Content -LiteralPath $OutLog -Tail 40
    }
    if (Test-Path -LiteralPath $ErrLog) {
        Write-Host "--- $ErrLog ---" -ForegroundColor DarkGray
        Get-Content -LiteralPath $ErrLog -Tail 40
    }
}

# ---------------- 停止 ----------------
if ($Stop) {
    Write-Step "停止前端和后端"
    Stop-Port $FrontendPort
    Stop-Port 8101
    Write-Ok "已停止前端和后端（MySQL / Redis / Docker 未停止）"
    exit 0
}

# ---------------- 目录与工具检查 ----------------
Write-Step "检查项目目录和运行环境"
if (-not (Test-Path -LiteralPath (Join-Path $Backend "mvnw.cmd"))) {
    Fail "找不到后端目录或 mvnw.cmd，请把项目放在脚本上一级目录。"
}
if (-not (Test-Path -LiteralPath (Join-Path $Frontend "package.json"))) {
    Fail "找不到前端目录或 package.json。"
}
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null

$npm = Get-Command "npm.cmd" -ErrorAction SilentlyContinue
if (-not $npm) { Fail "找不到 npm.cmd，请先安装 Node.js 并加入 PATH。" }

# JDK17：项目用 target 17，JDK21 的 Lombok 兼容性不稳
if (Test-Path -LiteralPath "C:\app\develop\Java17\bin\java.exe") {
    $env:JAVA_HOME = "C:\app\develop\Java17"
    $env:Path = "C:\app\develop\Java17\bin;$env:Path"
}
if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    Write-Ok "JDK: $env:JAVA_HOME"
} else {
    Write-WarnInfo "未检测到 JAVA_HOME，Maven 可能使用 PATH 中的 Java，请确认是 JDK17"
}

# 清掉可能覆盖 application.yml 的残留端口变量
Remove-Item Env:\SERVER__PORT -ErrorAction SilentlyContinue
Remove-Item Env:\SERVER_PORT -ErrorAction SilentlyContinue
$env:DB_PORT = "$DbPort"
$env:REDIS_PORT = "$RedisPort"
Write-Ok "MySQL=$DbPort  Redis=$RedisPort  前端=$FrontendPort  后端=8101"

# ---------------- 清理旧进程 ----------------
Write-Step "清理旧的 3000 / 8101 进程"
Stop-Port $FrontendPort
Stop-Port 8101
Start-Sleep -Seconds 1

# ---------------- MySQL / Redis ----------------
$needMysql = -not (Test-Port $DbPort)
$needRedis = -not (Test-Port $RedisPort)
if ($needMysql -or $needRedis) {
    Write-Step "MySQL / Redis 未全部就绪，尝试通过 Docker 启动"
    if (Ensure-Docker) {
        $env:MYSQL_PORT = "$DbPort"
        $env:REDIS_PORT = "$RedisPort"
        $code = Invoke-Compose @("mysql", "redis")
        if ($code -eq 0) {
            Write-Ok "已请求启动 mysql、redis，等待端口就绪..."
            if ($needMysql) { [void](Wait-Port $DbPort 120) }
            if ($needRedis) { [void](Wait-Port $RedisPort 60) }
        } else {
            Write-WarnInfo "Docker 启动 mysql/redis 失败，请检查 Docker 输出"
        }
    } else {
        Write-WarnInfo "Docker 不可用，无法自动启动 MySQL / Redis"
    }
}
if (Test-Port $DbPort) { Write-Ok "MySQL $DbPort 已就绪" } else { Fail "MySQL $DbPort 未启动。请先启动本机 MySQL，或启动 Docker Desktop 后重试。" }
if (Test-Port $RedisPort) { Write-Ok "Redis $RedisPort 已就绪" } else { Fail "Redis $RedisPort 未启动。请先启动本机 Redis，或启动 Docker Desktop 后重试。" }

# ---------------- Elasticsearch / RabbitMQ ----------------
$esUp = Test-Port 9200
$mqUp = Test-Port 5672
$useFull = $esUp -and $mqUp

if ($Full -and -not $useFull) {
    Write-Step "尝试启动 Elasticsearch / RabbitMQ（完整模式）"
    if (Ensure-Docker) {
        $code = Invoke-Compose @("elasticsearch", "rabbitmq")
        if ($code -eq 0) {
            Write-WarnInfo "首次构建 ES 镜像可能较慢，请耐心等待..."
            $esUp = Wait-Port 9200 300
            $mqUp = Wait-Port 5672 120
            $useFull = $esUp -and $mqUp
        } else {
            Write-WarnInfo "Docker 启动 elasticsearch/rabbitmq 失败，改用核心模式"
        }
    } else {
        Write-WarnInfo "Docker 不可用，改用核心模式"
    }
}

if ($useFull) {
    Write-Ok "Elasticsearch / RabbitMQ 已就绪，使用完整模式"
    Remove-Item Env:\SPRING_AUTOCONFIGURE_EXCLUDE -ErrorAction SilentlyContinue
    Remove-Item Env:\SPRING_RABBITMQ_HOST -ErrorAction SilentlyContinue
} else {
    Write-WarnInfo "Elasticsearch / RabbitMQ 未启动，使用核心模式（ES 搜索与题目同步暂不可用）"
    $env:SPRING_AUTOCONFIGURE_EXCLUDE = "com.alibaba.cloud.sentinel.custom.SentinelAutoConfiguration,org.springframework.boot.autoconfigure.data.elasticsearch.ElasticsearchRepositoriesAutoConfiguration"
    $env:SPRING_RABBITMQ_HOST = "false"
}

# ---------------- AI 模型配置 ----------------
# provider=gemini 实际走 OpenAI 兼容端点（见 application.yml ai.gemini.*），由环境变量决定真实/ mock
if ($MockAi) {
    Write-Step "AI 模型：使用本地 mock（-MockAi）"
    Remove-Item Env:\AI_PROVIDER -ErrorAction SilentlyContinue
    Remove-Item Env:\AI_MODEL -ErrorAction SilentlyContinue
    Remove-Item Env:\AI_BASE_URL -ErrorAction SilentlyContinue
    Remove-Item Env:\GEMINI_API_KEY -ErrorAction SilentlyContinue
    $aiMode = "mock"
} elseif (Test-Path -LiteralPath $ApiKeyCsv) {
    Write-Step "AI 模型：读取真实模型 API Key"
    $keyLine = Get-Content -LiteralPath $ApiKeyCsv | Where-Object { $_ -match '^\s*apiKey\s*,' } | Select-Object -First 1
    if (-not $keyLine) {
        try {
            $row = Import-Csv -LiteralPath $ApiKeyCsv | Where-Object { $_.apiKey } | Select-Object -First 1
            if ($row) { $keyLine = "apiKey,$($row.apiKey)" }
        } catch { }
    }
    if (-not $keyLine) {
        Write-WarnInfo "CSV 中未找到 apiKey 行，退回 mock 模式：$ApiKeyCsv"
        $aiMode = "mock"
    } else {
        $apiKey = ($keyLine -replace '^\s*apiKey\s*,', '').Trim().Trim('"')
        if (-not $apiKey) {
            Write-WarnInfo "解析到的 API Key 为空，退回 mock 模式"
            $aiMode = "mock"
        } else {
            # 清掉父进程残留，避免上一轮实验的模型/端点覆盖脚本参数
            Remove-Item Env:\AI_PROVIDER -ErrorAction SilentlyContinue
            Remove-Item Env:\AI_MODEL -ErrorAction SilentlyContinue
            Remove-Item Env:\AI_BASE_URL -ErrorAction SilentlyContinue
            Remove-Item Env:\GEMINI_API_KEY -ErrorAction SilentlyContinue
            $env:AI_PROVIDER = "gemini"
            $env:AI_MODEL = $AiModel
            $env:AI_BASE_URL = $AiBaseUrl
            $env:GEMINI_API_KEY = $apiKey
            $env:AI_TIMEOUT_SECONDS = "60"
            $aiMode = "$AiModel（真实模型）"
            Write-Ok ("API Key 已加载（长度 {0}），仅注入进程环境变量，不写任何文件" -f $apiKey.Length)
            Write-Ok "model=$AiModel"
        }
    }
} else {
    Write-WarnInfo "找不到 API Key CSV：$ApiKeyCsv，退回 mock 模式（可用 -ApiKeyCsv 指定路径，或 -MockAi 显式 mock）"
    $aiMode = "mock"
}

# ---------------- 启动后端 ----------------
Write-Step "启动后端（8101）"
Remove-Item -LiteralPath $BackendOut -Force -ErrorAction SilentlyContinue
Remove-Item -LiteralPath $BackendErr -Force -ErrorAction SilentlyContinue
$backendProc = Start-HiddenProcess $Backend "mvnw.cmd spring-boot:run" $BackendOut $BackendErr
Write-Ok "后端进程已拉起（PID $($backendProc.Id)），首次启动会下载 Maven 依赖..."

if (-not (Wait-Port 8101 300)) {
    Write-ErrInfo "后端启动超时，最近日志如下："
    Show-Logs $BackendOut $BackendErr
    Fail "后端启动失败。常见原因：MySQL 密码不对、Java 不是 JDK17、8101 被占用。"
}
Write-Ok "后端已就绪：http://localhost:8101/api"

# ---------------- 前端依赖 ----------------
Write-Step "检查前端依赖"
if (-not (Test-Path -LiteralPath (Join-Path $Frontend "node_modules"))) {
    Write-WarnInfo "未找到 node_modules，正在执行 npm install（可能需要几分钟）..."
    Push-Location $Frontend
    try {
        & npm.cmd install --no-audit --no-fund
    } finally {
        Pop-Location
    }
    if (-not (Test-Path -LiteralPath (Join-Path $Frontend "node_modules"))) {
        Fail "前端依赖安装失败，请手动在 mianshiya-next-frontend 下执行 npm install。"
    }
}
Write-Ok "前端依赖正常"

# ---------------- 启动前端 ----------------
Write-Step "启动前端（$FrontendPort）"

function Start-Frontend {
    Remove-Item -LiteralPath $FrontendOut -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $FrontendErr -Force -ErrorAction SilentlyContinue
    return Start-HiddenProcess $Frontend "npm run dev -- -p $FrontendPort" $FrontendOut $FrontendErr
}

$frontendProc = Start-Frontend
Write-Ok "前端进程已拉起（PID $($frontendProc.Id)），首次编译需要一点时间..."

if (-not (Wait-Port $FrontendPort 180)) {
    Write-WarnInfo "前端首次启动超时，清理 .next 缓存后重试一次..."
    Stop-Port $FrontendPort
    Start-Sleep -Seconds 2
    $nextDir = Join-Path $Frontend ".next"
    if (Test-Path -LiteralPath $nextDir) {
        Remove-Item -LiteralPath $nextDir -Recurse -Force -ErrorAction SilentlyContinue
    }
    $frontendProc = Start-Frontend
    if (-not (Wait-Port $FrontendPort 180)) {
        Write-ErrInfo "前端启动失败，最近日志如下："
        Show-Logs $FrontendOut $FrontendErr
        Fail "前端启动失败。可尝试手动进入 mianshiya-next-frontend 执行 npm run dev。"
    }
}
Write-Ok "前端已就绪：http://localhost:$FrontendPort"

# ---------------- 完成 ----------------
if (-not $NoBrowser) {
    Start-Process "http://localhost:$FrontendPort" | Out-Null
}

Write-Host ""
Write-Host "============================================" -ForegroundColor Green
Write-Host " 启动完成" -ForegroundColor Green
Write-Host " 前端: http://localhost:$FrontendPort" -ForegroundColor Green
Write-Host " 后端: http://localhost:8101/api" -ForegroundColor Green
Write-Host " 模式: $(if ($useFull) { '完整模式（含 ES / RabbitMQ）' } else { '核心模式（无 ES / RabbitMQ）' })" -ForegroundColor Green
Write-Host " AI:   $aiMode" -ForegroundColor Green
Write-Host " 日志: .logs\backend.out.log / .logs\frontend.out.log" -ForegroundColor Green
Write-Host " 停止: 双击 stop-all.bat 或运行 start-all.bat -Stop" -ForegroundColor Green
Write-Host "============================================" -ForegroundColor Green

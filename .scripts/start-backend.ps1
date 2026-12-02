﻿﻿﻿﻿﻿<#
.SYNOPSIS
  启动面试刷题平台后端（真实模型 qwen-plus）。API Key 运行时从 CSV 读取，只注入进程环境变量，绝不落盘。

.DESCRIPTION
  根因：application.yml 里 provider 是 ${AI_PROVIDER:mock}、gemini.api-key 是 ${GEMINI_API_KEY:}，
  从 IDEA 或不带环境变量启动会自动回落到 mock。本脚本在启动 jar 前把 provider / model / base-url /
  api-key 全部塞进当前进程的环境变量，java 子进程继承，从而稳定走真实模型，且 Key 不写入任何文件。

  安全约束：API Key 仅存在于本进程 + java 子进程的环境变量中；脚本不打印 Key 明文（只打印长度）。

.PARAMETER Build
  启动前先用 mvnw 重新打包（-DskipTests）。打包前必须先停掉正在运行的后端，否则 jar 被占用导致
  repackage 失败（Windows 下进程锁定 jar 文件）。

.PARAMETER ApiKeyCsv
  阿里云百炼 API Key 的 CSV 路径，需含一行 apiKey,<你的key>。默认指向本机下载目录，可被覆盖。

.PARAMETER Detach
  以后台分离进程启动（日志写入 backend-run.log），关闭终端不影响后端。默认前台运行，Ctrl+C 停止。

.PARAMETER Force
  端口被占用时仍继续启动（不推荐，容易起两个实例或 jar 锁冲突）。

.PARAMETER Port
  后端端口，默认 8101。

.EXAMPLE
  .\start-backend.ps1
  .\start-backend.ps1 -Build
  .\start-backend.ps1 -ApiKeyCsv D:\keys\bailian.csv -Detach
#>
[CmdletBinding()]
param(
    [switch]$Build,
    [string]$ApiKeyCsv = "c:\Users\16078\Downloads\默认业务空间-apiKey-8489881.csv",
    [switch]$Detach,
    [switch]$Force,
    [int]$Port = 8101,
    # 以下默认值刻意钉死，不继承环境里的残留值（本机残留过另一套实验地址会导致 404）。
    # 要切换模型/端点时显式传参：-Model qwen-turbo -BaseUrl https://...
    [string]$Model = "qwen-plus",
    [string]$BaseUrl = "https://ws-9zdsmx8sl8gfyius.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/chat/completions"
)

# 用 Continue 而非 Stop：java/mvn/npm 等原生命令会把进度写到 stderr，
# Stop 会把 NativeCommandError 当成终止错误导致脚本在启动前就退出。
# 失败统一靠 $LASTEXITCODE 显式判断 + Fail() 退出。
$ErrorActionPreference = "Continue"

# ---------- 路径：脚本目录的上一级即项目根 ----------
$Root = Split-Path -Parent $PSScriptRoot
$Backend = Join-Path $Root "mianshiya-next-backend"
$Jar = Join-Path $Backend "target\mianshiya-next-backend-0.0.1-SNAPSHOT.jar"

# ---------- 运行时默认值（仅 JDK 路径允许用环境变量 AI_JAVA_HOME 覆盖，模型/端点钉死见 param）----------
$JavaHome = if ($env:AI_JAVA_HOME) { $env:AI_JAVA_HOME } else { "C:\app\develop\Java17" }
$JavaExe = Join-Path $JavaHome "bin\java.exe"

function Fail($msg) {
    Write-Host ""
    Write-Host "[ERROR] $msg" -ForegroundColor Red
    exit 1
}

Write-Host "项目根: $Root"
Write-Host "后端目录: $Backend"

# ---------- 1. 依赖检查 ----------
if (-not (Test-Path -LiteralPath $JavaExe)) {
    Fail "找不到 java.exe: $JavaExe`n必须用 JDK17（JDK11 编不过 target 17，JDK21 会让 Lombok 崩溃）。`n可通过 -JavaHome 风格的环境变量 AI_JAVA_HOME 指定路径。"
}
$javaVer = (& $JavaExe -version 2>&1 | Select-Object -First 1) -join " "
Write-Host "JDK: $javaVer"

# ---------- 2. 端口占用检查 ----------
$listening = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
if ($listening -and -not $Force) {
    $owner = ($listening | Select-Object -First 1).OwningProcess
    Fail "端口 $Port 已被 PID=$owner 占用，后端可能已在运行。先停掉它，或加 -Force 强启。"
}

# ---------- 3. 读取 API Key（不落盘、不打印明文）----------
if (-not (Test-Path -LiteralPath $ApiKeyCsv)) {
    Fail "找不到 API Key CSV: $ApiKeyCsv`n用 -ApiKeyCsv 指定路径。CSV 里需有一行 apiKey,<你的key>。"
}
$keyLine = Get-Content -LiteralPath $ApiKeyCsv | Where-Object { $_ -match '^\s*apiKey\s*,' } | Select-Object -First 1
if (-not $keyLine) {
    # 兼容标准带表头 CSV：首行是列名时用 Import-Csv
    try {
        $row = Import-Csv -LiteralPath $ApiKeyCsv | Where-Object { $_.apiKey } | Select-Object -First 1
        if ($row) { $keyLine = "apiKey,$($row.apiKey)" }
    } catch { }
}
if (-not $keyLine) { Fail "CSV 中未找到 apiKey 行: $ApiKeyCsv" }
$apiKey = ($keyLine -replace '^\s*apiKey\s*,', '').Trim().Trim('"')
if (-not $apiKey) { Fail "解析到的 API Key 为空，请检查 CSV 格式（应为 apiKey,sk-xxx）。" }
Write-Host ("[OK] API Key 已加载（长度 {0}），仅注入进程环境变量，不会写入任何文件。" -f $apiKey.Length) -ForegroundColor Green

# ---------- 4. 可选：重新打包 ----------
if ($Build) {
    Write-Host "[build] mvnw package -DskipTests ..." -ForegroundColor Cyan
    Push-Location $Backend
    try {
        $env:JAVA_HOME = $JavaHome
        $env:Path = "$JavaHome\bin;$env:Path"
        & (Join-Path $Backend "mvnw.cmd") -q -DskipTests package
        if ($LASTEXITCODE -ne 0) {
            Fail "mvnw package 失败（exit=$LASTEXITCODE）。若报 'Unable to rename ... jar.original'，是 jar 被运行中的进程锁定，请先停掉后端再 -Build。"
        }
    } finally {
        Pop-Location
    }
}

# ---------- 5. 校验可执行 jar ----------
if (-not (Test-Path -LiteralPath $Jar)) {
    Fail "找不到可执行 jar: $Jar`n先运行 .\start-backend.ps1 -Build 打包。"
}

# ---------- 6. 注入环境变量（进程级，java 子进程继承；不写文件）----------
# 先清掉父进程残留的 AI_* 变量，避免上一轮实验的模型/端点覆盖脚本钉死的默认值（曾导致 404）。
Remove-Item -Path "Env:AI_PROVIDER" -ErrorAction SilentlyContinue
Remove-Item -Path "Env:AI_MODEL" -ErrorAction SilentlyContinue
Remove-Item -Path "Env:AI_BASE_URL" -ErrorAction SilentlyContinue
Remove-Item -Path "Env:GEMINI_API_KEY" -ErrorAction SilentlyContinue
$env:JAVA_HOME = $JavaHome
$env:Path = "$JavaHome\bin;$env:Path"
$env:AI_PROVIDER = "gemini"
$env:AI_MODEL = $Model
$env:AI_BASE_URL = $BaseUrl
$env:GEMINI_API_KEY = $apiKey
$env:AI_TIMEOUT_SECONDS = "60"
$env:DB_PORT = "3399"
$env:DB_PASSWORD = "123456"   # 显式覆盖系统可能残留的 DB_PASSWORD=123456789
# 清掉可能把端口改到 65010 的系统残留（Spring relaxed binding: SERVER__PORT -> server.port）
Remove-Item -Path "Env:SERVER__PORT" -ErrorAction SilentlyContinue

Write-Host ("[OK] provider={0}  model={1}" -f $env:AI_PROVIDER, $env:AI_MODEL) -ForegroundColor Green
Write-Host ("[OK] base-url={0}" -f $env:AI_BASE_URL)
Write-Host ("[OK] DB_PORT={0}（已显式覆盖系统残留 DB_PASSWORD）" -f $env:DB_PORT)

# ---------- 7. 启动 ----------
if ($Detach) {
    $outLog = Join-Path $Root "backend-run.log"
    $errLog = Join-Path $Root "backend-run.err.log"
    $p = Start-Process -FilePath $JavaExe -ArgumentList @("-jar", $Jar) `
        -WorkingDirectory $Backend `
        -RedirectStandardOutput $outLog -RedirectStandardError $errLog `
        -WindowStyle Hidden -PassThru
    Write-Host ""
    Write-Host "[OK] 后端已后台启动 PID=$($p.Id)" -ForegroundColor Green
    Write-Host "     标准输出日志: $outLog"
    Write-Host "     标准错误日志: $errLog"
    Write-Host "     接口就绪后访问: http://localhost:$Port/api/doc.html"
} else {
    Write-Host ""
    Write-Host "前台启动中（Ctrl+C 停止）..." -ForegroundColor Yellow
    Write-Host "------------------------------------------------------------"
    & $JavaExe -jar $Jar
}

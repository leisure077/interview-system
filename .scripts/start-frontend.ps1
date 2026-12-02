﻿﻿﻿﻿﻿<#
.SYNOPSIS
  启动面试刷题平台前端（Next.js），默认 http://localhost:3000。

.DESCRIPTION
  默认 dev 模式（npm run dev，带热更新）；加 -Prod 跑生产构建产物（next start）。
  浏览器侧默认打 http://localhost:8101（src/libs/request.ts 写死），无需配 .env。

.PARAMETER Prod
  跑生产模式 next start（会先检查/构建 .next 产物）。不指定则为 dev 模式。

.PARAMETER Build
  启动前强制重新 next build（仅 -Prod 时有意义）。

.PARAMETER Detach
  后台分离启动，日志写 frontend-run.log；默认前台运行。

.PARAMETER Port
  前端端口，默认 3000。

.EXAMPLE
  .\start-frontend.ps1
  .\start-frontend.ps1 -Prod
  .\start-frontend.ps1 -Prod -Build -Detach
#>
[CmdletBinding()]
param(
    [switch]$Prod,
    [switch]$Build,
    [switch]$Detach,
    [int]$Port = 3000
)

# 用 Continue 而非 Stop：npm 会把进度写到 stderr，Stop 会把 NativeCommandError
# 当成终止错误导致脚本退出。失败靠 $LASTEXITCODE 显式判断 + Fail() 退出。
$ErrorActionPreference = "Continue"

$Root = Split-Path -Parent $PSScriptRoot
$Frontend = Join-Path $Root "mianshiya-next-frontend"

function Fail($msg) {
    Write-Host ""
    Write-Host "[ERROR] $msg" -ForegroundColor Red
    exit 1
}

Write-Host "前端目录: $Frontend"

# 依赖检查
$npm = Get-Command "npm.cmd" -ErrorAction SilentlyContinue
if (-not $npm) { Fail "找不到 npm.cmd，请先安装 Node.js 并加入 PATH。" }
if (-not (Test-Path -LiteralPath (Join-Path $Frontend "package.json"))) { Fail "找不到前端目录: $Frontend" }

Push-Location $Frontend
try {
    # 依赖安装
    if (-not (Test-Path -LiteralPath (Join-Path $Frontend "node_modules"))) {
        Write-Host "[1/2] 安装前端依赖 (npm install) ..." -ForegroundColor Cyan
        & npm.cmd install
        if ($LASTEXITCODE -ne 0) { Fail "npm install 失败。" }
    }

    if ($Prod) {
        $buildId = Join-Path $Frontend ".next\BUILD_ID"
        if ($Build -or -not (Test-Path -LiteralPath $buildId)) {
            Write-Host "[2/2] 构建生产产物 (next build) ..." -ForegroundColor Cyan
            $env:NODE_OPTIONS = "--max-old-space-size=2048"
            & npm.cmd run build
            if ($LASTEXITCODE -ne 0) { Fail "next build 失败。" }
        } else {
            Write-Host "[2/2] 已有构建产物，跳过 build（改了源码加 -Build 重建）。"
        }
    }

    $modeLabel = if ($Prod) { "生产 (next start)" } else { "开发 (next dev)" }
    Write-Host ("[OK] 启动前端 {0}，端口 {1}" -f $modeLabel, $Port) -ForegroundColor Green

    if ($Detach) {
        $outLog = Join-Path $Root "frontend-run.log"
        $errLog = Join-Path $Root "frontend-run.err.log"
        $argsList = if ($Prod) { @("run", "start", "--", "-p", "$Port") } else { @("run", "dev", "--", "-p", "$Port") }
        $p = Start-Process -FilePath "npm.cmd" -ArgumentList $argsList `
            -WorkingDirectory $Frontend `
            -RedirectStandardOutput $outLog -RedirectStandardError $errLog `
            -WindowStyle Hidden -PassThru
        Write-Host "[OK] 前端已后台启动 PID=$($p.Id)，日志: $outLog" -ForegroundColor Green
        Write-Host "     就绪后访问: http://localhost:$Port"
    } else {
        Write-Host "前台启动中（Ctrl+C 停止）..." -ForegroundColor Yellow
        Write-Host "------------------------------------------------------------"
        if ($Prod) { & npm.cmd run start -- -p $Port } else { & npm.cmd run dev -- -p $Port }
    }
} finally {
    Pop-Location
}

@echo off
REM Launch frontend via PowerShell. -ExecutionPolicy Bypass avoids unsigned-script block
REM without changing the system execution policy.
REM Usage:
REM   start-frontend.cmd                     dev mode (HMR)
REM   start-frontend.cmd -Prod               production mode (next start)
REM   start-frontend.cmd -Prod -Build        rebuild then start
REM   start-frontend.cmd -Detach             detached (logs to frontend-run.log)
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-frontend.ps1" %*
endlocal

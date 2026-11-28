@echo off
REM Launch backend via PowerShell. -ExecutionPolicy Bypass avoids unsigned-script block
REM without changing the system execution policy.
REM Usage:
REM   start-backend.cmd                      foreground run
REM   start-backend.cmd -Build               package jar first, then run
REM   start-backend.cmd -Detach              detached (logs to backend-run.log)
REM   start-backend.cmd -ApiKeyCsv D:\keys\bailian.csv
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-backend.ps1" %*
endlocal

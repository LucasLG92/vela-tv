@echo off
setlocal
py -3.12 -V >nul 2>&1
if errorlevel 1 (
    python -I -B "%~dp0updater.py"
) else (
    py -3.12 -I -B "%~dp0updater.py"
)
if errorlevel 1 echo Revisa el mensaje anterior. Si falta Python, instala Python 3.12.
pause

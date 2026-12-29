@echo off
cd /d "%~dp0"
where py >nul 2>nul
if %errorlevel%==0 (
  py -3 server.py
  goto :eof
)
where python >nul 2>nul
if %errorlevel%==0 (
  python server.py
  goto :eof
)
echo 需要先安装 Python 3。
echo 打开 https://www.python.org/downloads/ 安装后，再双击一次「打开改稿台」。
pause

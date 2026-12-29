#!/bin/zsh
cd "$(dirname "$0")"
if ! command -v python3 >/dev/null 2>&1; then
  osascript -e 'display alert "需要先安装 Python 3" message "打开 https://www.python.org/downloads/ 安装。安装完成后，再双击一次「打开改稿台」。"'
  exit 1
fi
python3 server.py

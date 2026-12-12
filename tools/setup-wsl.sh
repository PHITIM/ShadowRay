#!/usr/bin/env bash
# 任一命令失败或使用未定义变量时停止，避免继续配置不完整的环境。
set -euo pipefail

# 兼容直接以管理员身份运行和普通用户通过 sudo 安装。
if (( EUID == 0 )); then
    apt=(apt-get)
else
    apt=(sudo apt-get)
fi

"${apt[@]}" update
"${apt[@]}" install -y --no-install-recommends \
    git curl unzip build-essential pkg-config ca-certificates python3 \
    golang-go openjdk-17-jdk-headless

# 打印工具版本，便于确认 WSL 中实际生效的开发环境。
git --version
go version
java -version
python3 --version

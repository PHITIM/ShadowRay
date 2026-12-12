#!/usr/bin/env bash
set -euo pipefail

if (( EUID == 0 )); then
    apt=(apt-get)
else
    apt=(sudo apt-get)
fi

"${apt[@]}" update
"${apt[@]}" install -y --no-install-recommends \
    git curl unzip build-essential pkg-config ca-certificates python3 \
    golang-go openjdk-17-jdk-headless

git --version
go version
java -version
python3 --version

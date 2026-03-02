#!/usr/bin/env bash
# 项目脚本统一环境设置：JDK 21 与常用路径
set -euo pipefail

export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="$PROJECT_ROOT/infrastructure/docker-compose.yml"

# Compose 项目名固定，只影响本项目的容器
export COMPOSE_PROJECT_NAME=barezen-saas

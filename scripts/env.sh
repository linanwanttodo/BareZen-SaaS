#!/usr/bin/env bash
# 项目脚本统一环境设置：JDK 21 与常用路径
set -euo pipefail

export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="$PROJECT_ROOT/infrastructure/docker-compose.yml"

# 基础设施口令从 infrastructure/.env 读取；缺失时给出明确提示
ENV_FILE="$PROJECT_ROOT/infrastructure/.env"
if [[ ! -f "$ENV_FILE" ]]; then
  echo "缺少 $ENV_FILE：请复制 infrastructure/.env.example 并填写口令" >&2
  exit 1
fi
set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a

# Compose 项目名固定，只影响本项目的容器
export COMPOSE_PROJECT_NAME=barezen-saas

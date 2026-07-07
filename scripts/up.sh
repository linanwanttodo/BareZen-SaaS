#!/usr/bin/env bash
# 启动完整本地环境：基础设施与 11 个后端服务
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

# Dockerfile 直接复制已构建的 jar；网关或任一服务缺 jar 就先构建一次
if ! ls "$PROJECT_ROOT"/backend/gateway/barezen-gateway/target/*.jar       "$PROJECT_ROOT"/backend/services/barezen-*-service/target/*.jar >/dev/null 2>&1; then
  bash "$PROJECT_ROOT/scripts/build.sh"
fi

docker compose -f "$COMPOSE_FILE" --profile infra --profile backend up -d --build --wait

docker compose -f "$COMPOSE_FILE" --profile infra --profile backend ps
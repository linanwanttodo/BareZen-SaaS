#!/usr/bin/env bash
# 启动完整本地环境：基础设施与 11 个后端服务
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

docker compose -f "$COMPOSE_FILE" --profile infra --profile backend up -d --build --wait

docker compose -f "$COMPOSE_FILE" --profile infra --profile backend ps
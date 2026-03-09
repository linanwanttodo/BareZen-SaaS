#!/usr/bin/env bash
# 跟踪本项目容器日志；可传入服务名
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

docker compose -f "$COMPOSE_FILE" --profile infra --profile backend logs -f "$@"
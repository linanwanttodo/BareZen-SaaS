#!/usr/bin/env bash
# 只停止本项目的容器，不影响用户其他容器
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

docker compose -f "$COMPOSE_FILE" --profile infra down

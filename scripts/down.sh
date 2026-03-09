#!/usr/bin/env bash
# 停止本项目全部容器；保留数据卷，不影响其他项目
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

docker compose -f "$COMPOSE_FILE" --profile infra --profile backend down
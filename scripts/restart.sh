#!/usr/bin/env bash
# 重启指定服务；不传参数时重启网关与全部业务服务
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

if [ "$#" -eq 0 ]; then
  docker compose -f "$COMPOSE_FILE" --profile backend restart
else
  docker compose -f "$COMPOSE_FILE" --profile backend restart "$@"
fi
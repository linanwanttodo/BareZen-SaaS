#!/usr/bin/env bash
# 启动本地基础设施（PostgreSQL、RabbitMQ、Nacos、Prometheus、Grafana、Alertmanager）
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

docker compose -f "$COMPOSE_FILE" --profile infra up -d

echo "基础设施启动中，健康状态："
docker compose -f "$COMPOSE_FILE" --profile infra ps

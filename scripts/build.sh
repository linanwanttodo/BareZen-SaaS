#!/usr/bin/env bash
# 构建后端与前端产物
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

"$PROJECT_ROOT/mvnw" -f "$PROJECT_ROOT/pom.xml" package -DskipTests
pnpm --dir "$PROJECT_ROOT/frontend" build
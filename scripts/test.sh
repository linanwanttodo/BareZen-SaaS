#!/usr/bin/env bash
# 运行后端与前端测试
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"

"$PROJECT_ROOT/mvnw" -f "$PROJECT_ROOT/pom.xml" verify
pnpm --dir "$PROJECT_ROOT/frontend" test
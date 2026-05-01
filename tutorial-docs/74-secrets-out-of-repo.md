# 第 74 步：基础设施口令外置

本步把 docker-compose 与数据库初始化脚本中的明文口令移出仓库。

## 1. 背景问题

外部审查确认：

1. `docker-compose.yml` 中 postgres、rabbitmq、grafana 的口令，JWT 签名密钥，
   Nacos 令牌全部是明文字面量。
2. `01-databases.sql` 中 10 个业务数据库用户的口令也是同一明文。
3. 任何读到仓库的人都能以这些口令连接本地基础设施，或把开发口令带入生产。

## 2. 修改内容

### 2.1 docker-compose.yml

全部口令改为环境变量引用，缺失时启动失败：

    POSTGRES_PASSWORD: ${BAREZEN_DB_PASSWORD:?set in .env}
    RABBITMQ_DEFAULT_PASS: ${BAREZEN_RABBITMQ_PASSWORD:?set in .env}
    GF_SECURITY_ADMIN_PASSWORD: ${BAREZEN_GRAFANA_ADMIN_PASSWORD:?set in .env}
    NACOS_AUTH_TOKEN: ${BAREZEN_NACOS_AUTH_TOKEN:?set in .env}
    BAREZEN_GATEWAY_JWT_SECRET: ${BAREZEN_JWT_SECRET:?set in .env}
    BAREZEN_IDENTITY_JWT_SECRET: ${BAREZEN_JWT_SECRET:?set in .env}
    BAREZEN_DB_PASSWORD: ${BAREZEN_DB_PASSWORD:?set in .env}
    BAREZEN_RABBITMQ_PASSWORD: ${BAREZEN_RABBITMQ_PASSWORD:?set in .env}

变量只有五个：数据库口令、Rabbit 口令、Grafana 口令、Nacos 令牌、JWT 密钥。

### 2.2 数据库初始化脚本

`01-databases.sql` 改名为 `01-databases.sh`。postgres 官方镜像会执行
`/docker-entrypoint-initdb.d` 下的 `.sh` 文件，SQL 通过非引号 heredoc 展开口令：

    : "${BAREZEN_DB_PASSWORD:?BAREZEN_DB_PASSWORD 未设置}"
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<SQL
    CREATE ROLE identity_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    ...
    SQL

SQL 主体不变，只有口令行从字面量换成变量。

### 2.3 环境文件

新增 `infrastructure/.env.example`，列出五个变量与填写说明，不含真实口令。
`.gitignore` 增加 `infrastructure/.env` 与通用 `.env` 忽略，同时补齐 AI 工具产物兜底规则。

### 2.4 启动脚本

`scripts/env.sh` 在加载时读取 `infrastructure/.env`：

    ENV_FILE="$PROJECT_ROOT/infrastructure/.env"
    if [[ ! -f "$ENV_FILE" ]]; then
      echo "缺少 $ENV_FILE：请复制 infrastructure/.env.example 并填写口令" >&2
      exit 1
    fi
    set -a
    source "$ENV_FILE"
    set +a

up、down、infra-up、logs、restart 全部经过 env.sh，行为不变。

## 3. 迁移步骤

已有环境从旧版本升级：

    cp infrastructure/.env.example infrastructure/.env
    # 在 .env 中填入与旧 compose 相同的口令，容器与数据卷无需重建

新环境：

    cp infrastructure/.env.example infrastructure/.env
    # 填入新口令
    scripts/up.sh

## 4. 验证

    bash -c 'source scripts/env.sh && docker compose -f "$COMPOSE_FILE" --profile infra --profile backend config >/dev/null'

输出 CONFIG_OK 即变量完整。缺少 .env 时：

    scripts/up.sh
    缺少 .../infrastructure/.env：请复制 infrastructure/.env.example 并填写口令

运行中的容器用现有数据卷继续工作，口令值保持不变。

## 5. 设计取舍

1. 缺失变量用 `:?` 立即失败，而不是静默用空口令启动。
2. 变量按用途命名（数据库、Rabbit、Grafana、Nacos、JWT），不为每个服务设独立变量；
   生产部署时可用密钥管理按服务注入不同值，变量名不变。
3. 初始化脚本用 `.sh` 而不是保留 `.sql`。官方镜像只对 `.sh` 做环境展开，
   不引入自定义 entrypoint。
4. `.gitignore` 同时补齐 AI 工具产物与本地密钥的兜底规则，避免以后误提交。

## 6. 对应提交

    d377bc4 feat: 基础设施口令外置到 env 文件

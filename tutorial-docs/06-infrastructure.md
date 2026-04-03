# 第 06 步：添加本地基础设施与数据库初始化

> 本步只完成 Docker Compose 基础设施、数据库幂等初始化和启停脚本，不启动任何后端服务。

## 1. 本步目标

1. 建立 `infrastructure/docker-compose.yml`：PostgreSQL、Redis、RabbitMQ、Nacos、Prometheus、Grafana、OTel Collector。
2. 为 10 个业务服务创建独立逻辑库和独立用户，初始化脚本幂等。
3. 固定 RabbitMQ 与 Nacos 的本地配置，处理 Nacos 3.1.1 的启动变量要求。
4. 预置 Prometheus 抓取配置和 Grafana 数据源。
5. 提供只作用于本项目容器的启停脚本。

## 2. 非目标

1. 不启动 Gateway 和 10 个服务，网关在第 07 步。
2. 不创建 `service_metadata` 表或任何业务表。
3. 不配置生产部署，生产配置模板在后续步骤。
4. 不实现 OTel 的后端导出，开发环境用 debug 输出。
5. 数据库密码为本地开发固定值；生产环境必须通过环境变量注入。

## 3. 前置条件

1. 已完成第 01 至 05 步。
2. Docker 29.1.3 与 Docker Compose 2.40.3 可用：

```bash
docker --version
docker compose version
```

## 4. 新增或修改的文件

```text
infrastructure/
├── docker-compose.yml                        新增
├── postgres/init/01-databases.sql            新增
├── rabbitmq/
│   ├── rabbitmq.conf                         新增
│   └── definitions.json                      新增
├── nacos/nacos.properties                    新增
├── prometheus/prometheus.yml                 新增
├── grafana/provisioning/datasources/prometheus.yml  新增
└── otel/otel-collector-config.yaml           新增

scripts/
├── env.sh                                    新增
├── infra-up.sh                               新增
└── infra-down.sh                             新增

tutorial-docs/
├── 06-infrastructure.md                      新增
├── README.md                                 更新步骤索引
└── COMMIT_LEDGER.md                          更新第 06 步状态
```

## 5. 执行命令

### 5.1 Compose 结构

```text
项目名：barezen-saas（固定，避免与用户已有容器冲突）
profile infra：postgres、redis、rabbitmq、nacos、prometheus、grafana、otel-collector
profile backend：gateway 与 10 个服务（后续步骤填充）
```

所有端口只绑定 `127.0.0.1`，包括数据库、Redis、RabbitMQ 管理端、Nacos、Prometheus 和 Grafana。
管理端口不映射到 `0.0.0.0`。

### 5.2 镜像版本

| 组件 | 镜像 |
|---|---|
| PostgreSQL | postgres:16.4-alpine |
| Redis | redis:7.4.1-alpine |
| RabbitMQ | rabbitmq:4.0.5-management-alpine |
| Nacos | nacos/nacos-server:v3.1.1 |
| Prometheus | prom/prometheus:v3.1.0 |
| Grafana | grafana/grafana:11.4.0 |
| OTel Collector | otel/opentelemetry-collector-contrib:0.115.1 |

全部固定版本，不使用 `latest`。

### 5.3 Nacos 3.1.1 启动要求

即使 `NACOS_AUTH_ENABLE=false`，也必须提供：

```text
NACOS_AUTH_TOKEN=<非空字符串>
NACOS_AUTH_IDENTITY_KEY=<非空字符串>
NACOS_AUTH_IDENTITY_VALUE=<非空字符串>
```

否则容器启动失败。健康检查使用 `/nacos/v1/ns/operator/metrics`，
`/nacos/v1/console/health/readiness` 在 3.1.1 返回 404，不使用。

### 5.4 数据库初始化

`postgres/init/01-databases.sql` 创建 10 个逻辑库与 10 个用户：

```text
identity_db / tenant_db / catalog_db / subscription_db / payment_db
billing_db / usage_db / entitlement_db / webhook_db / notification_db
```

幂等方式：`CREATE DATABASE` 在初始化目录只执行一次；角色用 `DO $$ IF NOT EXISTS` 保护。
每个用户只拥有自己数据库的权限，不跨库授权。不创建任何业务表，
业务阶段由各服务自己的 Flyway 迁移建表。

### 5.5 Prometheus 与 Grafana

Prometheus 配置 11 个抓取目标（Gateway + 10 个服务），抓取路径为管理端口的
`/actuator/prometheus`，间隔 15 秒，超时 5 秒。目标使用 Compose 服务名，
服务未启动时 Prometheus 自动重试，不需要 `depends_on`（跨 profile 依赖会让
`docker compose config` 校验失败）。

Grafana 预置 Prometheus 数据源，不创建业务面板。

### 5.6 OTel Collector

接收 OTLP（gRPC 4317、HTTP 4318），配置 `memory_limiter` 与 `batch` 处理器，
开发环境使用 `debug` 导出。端口不发布到宿主机，只在容器网络内可达。

### 5.7 启停脚本

```bash
scripts/infra-up.sh      启动基础设施
scripts/infra-down.sh    停止基础设施
```

`env.sh` 统一设置 JDK 21 与 `COMPOSE_PROJECT_NAME=barezen-saas`。
停止脚本通过 Compose 项目名精确操作，不影响用户其他容器。

### 5.8 验证

```bash
docker compose -f infrastructure/docker-compose.yml --profile infra config
docker compose -f infrastructure/docker-compose.yml --profile infra --profile backend config
```

## 6. 预期输出

两条 config 命令都无报错退出，`--profile infra` 输出包含 7 个服务定义。

## 7. 验证命令

```bash
docker compose -f infrastructure/docker-compose.yml --profile infra config | grep -c 'container_name'
```

预期输出 `7`。

```bash
grep -c 'CREATE DATABASE' infrastructure/postgres/init/01-databases.sql
```

预期输出 `10`。

```bash
grep -rn 'service_metadata' infrastructure/ || echo '无 service_metadata'
```

## 8. 常见问题

**`docker compose config` 报 `service "prometheus" depends on undefined service "gateway"`。**
跨 profile 的 `depends_on` 在单独校验 infra profile 时不成立。Prometheus 抓取失败会自动重试，
删掉该依赖即可。

**Nacos 容器反复退出。**
检查三个 `NACOS_AUTH_*` 变量是否都非空。3.1.1 关闭认证也强制要求这些变量。

**数据库初始化脚本执行了两次报错。**
`/docker-entrypoint-initdb.d` 中的脚本只在数据卷首次初始化时执行一次；
需要重新执行时先 `docker compose down -v` 清理本项目卷（只影响 barezen-saas 项目）。

**健康检查一直不通过。**
Nacos 的就绪时间较长，`start_period` 已设为 30 秒；仍失败时查看
`docker logs barezen-nacos` 确认 JVM 参数与变量。

**端口被占用。**
所有端口只绑定 127.0.0.1；本机已有同名端口服务时，需要先停掉本机的旧进程，
不要修改 Compose 端口绑定。

## 9. 提交说明

```text
提交说明：build: 添加本地基础设施与数据库初始化
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    build: 添加本地基础设施与数据库初始化
    e22d05e

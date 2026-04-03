# 第 23 步：全量集成与验收

> 本步把 11 个后端服务接入 Compose，执行一次完整的启动、验收与停止。
> 业务功能仍未实现，本步验收的是工程骨架与运行链路。

## 1. 本步目标

1. Compose 增加 10 个业务服务，与网关一起由 `backend` profile 启动。
2. 修正联调中暴露的配置与代码问题。
3. 执行后端全量构建、单服务构建、前端安装/构建/测试/端到端冒烟。
4. 全量启动后验证 Nacos 注册、数据库连接、网关边界、RabbitMQ 拓扑、Prometheus 目标、前端页面与日志脱敏。
5. 提供启动、停止、重启、构建、测试、日志六个脚本，停止只影响本项目容器。
6. 记录真实结果，不把未验证项写成通过。

## 2. 非目标

1. 不实现任何业务 API。
2. 不接入真实支付渠道、邮件或短信服务。
3. 不部署到远程环境，不配置 CI。
4. 不验证多实例、故障转移和压测。

## 3. 前置条件

1. 已完成第 00 至 22 步。
2. JDK 21、Docker Compose、pnpm 可用。
3. 本机 8080、8848、5432、5672 等端口空闲。
4. 如果本机 6379 已被其他项目占用，用 `BAREZEN_REDIS_PORT=6380` 覆盖映射端口。

## 4. 新增或修改的文件

```text
assets/brand/logo-wide.png                     新增：README 横幅
assets/brand/logo-round.png                    新增：圆形图标
README.md                                      修改：加入项目横幅
backend/gateway/barezen-gateway/
├── src/main/java/.../status/ServiceDiscoveryAddresses.java   修改：健康探测使用管理端口
├── src/main/java/.../status/ServiceStatusProbe.java          修改：修复聚合结果转换
└── src/main/resources/application.yml                        修改：CORS 默认端口
backend/platform/barezen-common-web/
├── src/main/java/.../error/GlobalExceptionHandler.java       修改：静态资源缺失返回 404
└── src/test/java/.../error/GlobalExceptionHandlerTest.java   修改：补充用例
frontend/apps/*/index.html                     修改：favicon 引用
frontend/apps/*/public/favicon.png             新增：圆形图标
frontend/apps/hosted-checkout/vite.config.ts   修改：开发代理
frontend/apps/admin-console/package.json       修改：无测试文件时通过
infrastructure/docker-compose.yml              修改：10 个服务、Redis 端口变量、移除死配置
infrastructure/nacos/nacos.properties          修改：认证变量映射
infrastructure/postgres/init/01-databases.sql  修改：注释与实际行为一致
infrastructure/rabbitmq/definitions.json       删除：未加载且密码为空的死配置
scripts/{up,down,restart,build,test,logs}.sh   新增
tutorial-docs/23-integration-and-acceptance.md 新增
tutorial-docs/README.md                        更新步骤索引
tutorial-docs/COMMIT_LEDGER.md                 更新第 23 步状态
```

## 5. 执行命令

### 5.1 构建与测试

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"

./mvnw verify
./mvnw -pl backend/services/barezen-identity-service -am verify

pnpm --dir frontend install --frozen-lockfile
pnpm --dir frontend build
pnpm --dir frontend test
pnpm --dir frontend test:e2e
```

### 5.2 Compose 校验与启动

```bash
docker compose -f infrastructure/docker-compose.yml --profile infra --profile backend config
BAREZEN_REDIS_PORT=6380 bash scripts/up.sh
```

### 5.3 验收命令

```bash
curl -s http://127.0.0.1:8080/platform-api/v1/system/services
curl -s 'http://127.0.0.1:8848/nacos/v1/ns/service/list?pageNo=1&pageSize=100&namespaceId=public'
curl -s http://127.0.0.1:9090/api/v1/targets
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8080/internal-api/v1/service-info
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8080/admin-api/v1/products
```

### 5.4 停止

```bash
bash scripts/down.sh
```

## 6. 预期输出

后端全量构建：

```text
Tests run: 83, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

前端：

```text
6 passed (4.4s) / 12 skipped
```

服务状态聚合：

```json
{"data":{"services":[{"name":"barezen-gateway","status":"UP",...}]},"error":null}
```

Nacos 注册数量 11，Prometheus 目标 11 个且全部 `up`。
网关拒绝内部路径：`/internal-api/v1/service-info` 与 `/admin-api/v1/products` 均返回 404。
dev 环境状态聚合返回 200；prod profile 未实现管理员认证时返回 403。
Actuator 管理端口只暴露 `health,info,prometheus`，未暴露端点返回 404。

## 7. 验证结果

| 项目 | 结果 |
|---|---|
| 后端全量 `./mvnw verify` | 83 个测试通过，BUILD SUCCESS |
| 单服务 `-pl identity -am verify` | 通过 |
| 前端安装（冻结锁文件） | 通过 |
| 前端构建（4 应用 + 5 包 + 文档站） | 通过 |
| 前端单元测试 | 通过（api-client 3 个用例） |
| Playwright 冒烟 | 6 passed / 12 skipped |
| Compose 配置校验 | 通过 |
| 全量启动 | 17 个容器，11 个服务全部 healthy |
| Nacos 注册 | 11 个服务 |
| 数据库连接 | 10 个库，每库 5 个连接 |
| Flyway | 已接线，迁移目录为空，无失败 |
| 网关路由 | 白名单端点 200，内部路径 404 |
| CORS | 允许来源返回对应头，其他来源 403 |
| 管理端口 | 未映射到主机，仅容器网络可达 |
| RabbitMQ | `barezen.events`、`barezen.events.dlx` 持久化，无残留队列 |
| Prometheus | 11/11 目标 up |
| 日志敏感字段 | 应用容器日志未出现密码、Token、卡号字段 |
| 停止脚本 | 仅停止本项目容器，其他容器不受影响 |

## 8. 联调中发现的问题与修复

**服务状态全部 UNKNOWN。**
`Mono.zipDelayError` 的回调参数是 `Object[]`，直接强转 `ServiceStatusResult[]` 会抛类型转换异常，
被兜底逻辑统一记为 UNKNOWN。改为逐项 `cast` 后，11 个服务全部 UP。

**健康探测命中业务端口。**
服务实例注册的是 8080，健康端点只在 19090。探测地址改为 `http://<host>:19090`；
注册中心不可用时退回 Compose 服务名，同样使用 19090。

**Nacos 3.1.1 启动报 `Empty identity` 与 Token 非法。**
自定义 `nacos.properties` 覆盖了镜像默认文件，丢失了
`nacos.core.auth.server.identity.*` 与 Token 的变量映射。补回映射，并使用长度 32 字节、
符合 Base64 的本地开发 Token。

**未暴露的 Actuator 端点返回 500。**
静态资源缺失异常被通用异常处理当成未知错误。补充 `NoResourceFoundException` 处理，返回 404 与统一错误结构。

**管理后台无测试文件导致 `pnpm test` 失败。**
与其他应用一致，使用 `vitest run --passWithNoTests`。

**RabbitMQ definitions 是死配置。**
`definitions.json` 挂载后没有 `load_definitions`，且用户密码哈希为空，永远不会生效。
删除该文件与挂载，用户与权限由 `RABBITMQ_DEFAULT_USER/PASSWORD` 创建。

**托管结账开发环境没有 API 代理。**
补齐 `/platform-api` 代理，dev 下可以读取平台环境；生产仍由部署层提供同源入口。

## 9. 提交流程

```text
提交说明：chore: 完成全量集成与验收
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    chore: 完成全量集成与验收
    3267d54

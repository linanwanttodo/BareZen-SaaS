# 第 99 步：生产就绪加固

上线前复核暴露了四类「开发态看不出、生产态必现」的问题：无效密钥不受限流、
Outbox 超限后无限重扫、仓库只有 dev 编排、死信只能看不能重放。
本步逐项收口，并移除从未接线的 Redis 与追踪组件。

## 1. 开放 API 限流前置

`GatewayAuthFilter` 原先在 API Key 验签成功后才计数，无效 Key 的爆破既不
受限流约束，每次尝试还会向租户服务发起一次实时校验。调整后：

1. 限流键改为「客户端 IP + 原始 Key 哈希」，在验签之前判断。
2. 校验通过后不再重复计数。
3. `ApiKeyRateLimiter` 在窗口表超过 1 万个键时清理过期窗口，
   避免随机 Key 把内存撑大。

`GatewayAuthFilterTest.openApiRateLimitAppliesBeforeKeyVerification` 固定行为：
同一个无效 Key 第一次返回 401，超过配额后返回 429。

## 2. Outbox 停止重扫

两个 Outbox 调度器在失败达到 10 次后只打日志，不更新 `nextAttemptAt`，
旧事件每 2 秒被重新扫出。现在超限时把 `nextAttemptAt` 推到一年后，
记录保留等待人工重置。同时移除调度方法上的 `@Transactional`：
一批 50 条事件不再共用一个长事务，单条落库失败不会回滚整批已发布标记。

## 3. 生产编排

新增 `infrastructure/docker-compose.prod.yml`，与基础文件叠加使用：

    docker compose -f docker-compose.yml -f docker-compose.prod.yml \
      --profile infra --profile backend up -d

1. 12 个后端容器统一切到 `prod` profile。
2. `BAREZEN_INTERNAL_TOKEN`、`BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS`
   必填，缺失时 compose 直接报错。
3. 支付渠道与 SMTP 变量显式透传，不使用开发默认值。
4. `docs/DEPLOYMENT.md` 补「生产覆盖」与内部令牌说明。

## 4. 死信重放

新增 `scripts/replay-dlq.py`：

    python3 scripts/replay-dlq.py --list
    python3 scripts/replay-dlq.py --queue <队列名> --limit 20
    python3 scripts/replay-dlq.py --queue <队列名> --yes --limit 20

默认只预览，`--yes` 才实际消费。消息按 `x-death` 头回到原交换机与原路由键；
发布失败的消息写入 `dlq-replay-failed-*.json`，不会静默丢失。
管理接口与凭据通过 `RABBITMQ_MGMT_URL`、`RABBITMQ_USER`、
`RABBITMQ_PASSWORD`（或 `BAREZEN_RABBITMQ_*`）注入。

## 5. 移除死配置

1. 删除 compose 中的 Redis 服务与数据卷；网关限流是单实例内存实现，
   当前没有服务依赖 Redis。
2. 删除 `otel-collector` 服务与配置：仓库没有任何 OTLP 发送端，
   Collector 从未收到数据。
3. 删除部署文档中的 6379、4317、4318 端口，同步更新 README 与
   `docs/TECH_STACK.md`。
4. `.gitignore` 增加 Python 缓存目录。

## 6. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw verify

    cd infrastructure
    BAREZEN_INTERNAL_TOKEN=test BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS=https://app.example.com \
      BAREZEN_SMTP_HOST=smtp.example.com \
      docker compose --profile infra --profile backend \
      -f docker-compose.yml -f docker-compose.prod.yml config >/dev/null

    cd ../frontend
    pnpm build
    pnpm test:e2e

全量 504 个测试通过；前端四个应用构建成功；e2e 8 个用例通过；
合并后的 compose 中 12 个后端服务均为 `prod` profile。

## 7. 设计取舍

1. 限流键包含 IP，避免只按 Key 哈希时同一来源轮换随机 Key 绕开配额；
   代价是同一 NAT 出口的多个客户端共享配额，符合开放 API 的常见策略。
2. 内存限流保留单实例语义，多实例部署需要外部计数存储，已在代码注释与
   设计文档中标注；移除 Redis 服务不代表否定该方案，只是当前没有接线。
3. Outbox 超限保留记录而不是删除，便于人工排查与重置；
   一年后的时间戳实现简单，不需要额外的状态列。
4. 死信重放工具默认只读，生产操作必须显式 `--yes`，降低误操作风险。

## 8. 对应提交

    fe16b34 fix: 开放 API 限流前置到验签之前
    3cb3a0b fix: Outbox 达到重试上限后停止重扫
    9c75f3f feat: 添加生产编排覆盖与死信重放工具
    3f75849 chore: 移除未使用的 Redis 与追踪组件

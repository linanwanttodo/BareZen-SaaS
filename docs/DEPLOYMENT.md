# 部署

## 1. 前置条件

1. Docker 与 Docker Compose。
2. JDK 21 与 Maven Wrapper（本地构建）。
3. Node.js 24 与 pnpm 12（前端构建）。
4. 至少 8 GB 可用内存与 10 GB 磁盘。

## 2. 本地启动

    cd infrastructure
    docker compose --profile infra --profile backend up -d --build

只启动基础设施：

    docker compose --profile infra up -d

停止：

    docker compose --profile infra --profile backend down

查看日志：

    docker compose logs -f gateway subscription-service

## 3. 端口

| 端口 | 用途 |
|---|---|
| 8080 | 网关 |
| 5432 | PostgreSQL |
| 5672 / 15672 | RabbitMQ |
| 8848 / 9848 | Nacos |
| 9090 | Prometheus |
| 3000 | Grafana |
| 5130 / 5131 / 5132 / 5176 | 管理后台、开发者门户、托管结账、文档站 |

所有端口只绑定 `127.0.0.1`。业务服务的 8080 与 19090 只在容器网络内可达。

## 4. 镜像构建

后端镜像使用各服务的 `Dockerfile`，复制 `target/*.jar`。
构建镜像前必须先生成可执行 Jar：

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -DskipTests package
    cd infrastructure
    docker compose --profile infra --profile backend build

直接运行 `mvn test` 不会重新打包 Jar，容器会使用旧产物。

前端：

    cd frontend
    pnpm install --frozen-lockfile
    pnpm build

## 5. 环境变量

| 变量 | 说明 |
|---|---|
| `SPRING_PROFILES_ACTIVE` | dev 或 prod |
| `BAREZEN_DB_URL` / `BAREZEN_DB_USERNAME` / `BAREZEN_DB_PASSWORD` | 数据库连接 |
| `BAREZEN_RABBITMQ_*` | 消息连接 |
| `BAREZEN_IDENTITY_JWT_SECRET` | 身份服务签名密钥，至少 32 字节 |
| `BAREZEN_GATEWAY_JWT_SECRET` | 网关验签密钥，与身份服务一致 |
| `BAREZEN_INTERNAL_TOKEN` | 全部后端服务与网关共享的内部令牌，生产必填 |
| `BAREZEN_CLIENTS_IDENTITY_BASE_URL` | 租户服务访问身份服务的地址 |
| `BAREZEN_CLIENTS_CATALOG_BASE_URL` | 订阅与账单服务访问目录服务的地址 |
| `BAREZEN_CLIENTS_PAYMENT_BASE_URL` | 订阅服务访问支付服务的地址 |
| `BAREZEN_CLIENTS_SUBSCRIPTION_BASE_URL` | 通知服务访问订阅服务的地址 |
| `BAREZEN_CLIENTS_NOTIFICATION_BASE_URL` | 身份服务访问通知服务的地址 |
| `BAREZEN_IDENTITY_VERIFICATION_BASE_URL` | 注册邮件验证链接前缀，指向开发者门户公开地址 |
| `BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS` | 允许的浏览器来源，逗号分隔 |
| `BAREZEN_PLATFORM_API_BASE` / `BAREZEN_PLATFORM_DOCS_URL` | 对外地址 |
| `BAREZEN_NOTIFICATION_PROVIDER` | `logging`（仅 dev）或 `smtp`（生产必须） |
| `BAREZEN_SMTP_*` | 邮件服务器配置；生产必须启用 STARTTLS 或 SSL |
| `BAREZEN_WEBHOOK_ALLOW_PRIVATE_TARGETS` | 是否允许投递到私网，默认 false |
| `BAREZEN_WEBHOOK_SECRET_ENCRYPTION_KEY` | Webhook 端点密钥静态加密主密钥（Base64 32 字节），非 dev 环境必填；`openssl rand -base64 32` 生成，丢失后无法解密存量密钥 |
| `BAREZEN_TENANT_API_SECRET_ENCRYPTION_KEY` | 开放 API 应用签名密钥静态加密主密钥（Base64 32 字节），非 dev 环境必填；生成方式同上 |
| `BAREZEN_WEBHOOK_EXHAUSTED_REPLAY_AFTER_SECONDS` | EXHAUSTED 投递自动重排等待秒数，默认 86400 |
| `BAREZEN_NOTIFICATION_DLQ_MAX_REPLAY_DEATHS` | 通知死信自动重放的最大 `x-death` 次数，默认 24 |
| `BAREZEN_TENANT_SCOPE_ENFORCEMENT` | 是否开启租户级资源归属校验；生产覆盖文件强制开启 |
| `BAREZEN_PAYMENTS_STRIPE_SECRET_KEY` | Stripe 密钥，未配置时 Stripe 渠道不可用 |
| `BAREZEN_PAYMENTS_STRIPE_WEBHOOK_SECRET` | Stripe Webhook 验签密钥 |
| `BAREZEN_PAYMENTS_STRIPE_API_BASE` | Stripe API 地址，默认官方地址 |
| `BAREZEN_PAYMENTS_ALIPAY_APP_ID` / `BAREZEN_PAYMENTS_ALIPAY_PRIVATE_KEY` / `BAREZEN_PAYMENTS_ALIPAY_PUBLIC_KEY` | 支付宝应用与 RSA2 密钥 |
| `BAREZEN_PAYMENTS_ALIPAY_NOTIFY_URL` / `BAREZEN_PAYMENTS_ALIPAY_GATEWAY` | 支付宝通知与网关地址 |
| `BAREZEN_PAYMENTS_WECHAT_MCH_ID` / `BAREZEN_PAYMENTS_WECHAT_APP_ID` / `BAREZEN_PAYMENTS_WECHAT_SERIAL_NO` | 微信支付商户参数 |
| `BAREZEN_PAYMENTS_WECHAT_PRIVATE_KEY` / `BAREZEN_PAYMENTS_WECHAT_NOTIFY_URL` | 微信支付私钥与通知地址 |
| `BAREZEN_PAYMENTS_WECHAT_API_V3_KEY` / `BAREZEN_PAYMENTS_WECHAT_PLATFORM_PUBLIC_KEY` | 微信回调解密与验签 |
| `BAREZEN_PAYMENTS_MANUAL_ENABLED` | 手工支付渠道开关，prod 默认 false，仅本地开发设为 true |
| `BAREZEN_OPEN_API_RATE_LIMIT` | 每个应用每分钟开放 API 上限，0 为关闭 |
| `BAREZEN_OPEN_API_IP_RATE_LIMIT` | 每个来源地址每分钟开放 API 上限，0 为关闭 |
| `BAREZEN_GATEWAY_TRUSTED_PROXIES` | 受信代理地址，逗号分隔；只有这些地址转发的 `X-Forwarded-For` 被采用 |
| `BAREZEN_ALERT_WEBHOOK_URL` | Alertmanager critical 告警的 webhook 地址；未配置时告警只在 UI 可见 |
| `BAREZEN_NACOS_USERNAME` / `BAREZEN_NACOS_PASSWORD` | 生产 Nacos 认证凭据，服务端与全部客户端共用 |
| `BAREZEN_NACOS_IDENTITY_KEY` / `BAREZEN_NACOS_IDENTITY_VALUE` | 生产 Nacos 服务端身份标识 |
| `BAREZEN_REDIS_URL` / `BAREZEN_REDIS_PASSWORD` | 网关共享存储：nonce 去重与开放 API 限流计数；生产必须带访问密码 |

生产必须通过密钥管理注入，不得提交到仓库。

### 5.1 生产覆盖

`docker-compose.prod.yml` 把所有服务切到 `prod` profile，并要求
`BAREZEN_INTERNAL_TOKEN`、`BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS`、
SMTP 与支付渠道密钥显式注入：

    docker compose -f docker-compose.yml -f docker-compose.prod.yml \
      --profile infra --profile backend up -d

生产 compose 不做任何默认值回退；缺少必填项时在启动阶段报错。

### 5.2 死信重放

死信队列保留 14 天。需要重放时使用仓库脚本（默认只读预览，`--yes` 才消费）：

    python3 scripts/replay-dlq.py --list
    python3 scripts/replay-dlq.py --queue <队列名> --limit 20
    python3 scripts/replay-dlq.py --queue <队列名> --yes --limit 20

脚本按 `x-death` 头把消息发回原交换机与原路由键，并保留除 `x-death` 外的
原始消息头（写入管理接口的 `properties.headers`）；发布失败或未路由的消息
会连同消息头与 payload 保存到当前目录的 `dlq-replay-failed-*.json`，不会静默丢失。
管理接口地址与凭据通过 `RABBITMQ_MGMT_URL`、`RABBITMQ_USER`、
`RABBITMQ_PASSWORD`（或 `BAREZEN_RABBITMQ_*`）注入。

### 5.3 空库首次部署

全新生产环境按以下顺序完成首管理员：

1. `docker compose ... up -d` 启动全栈，Flyway 自动执行迁移
   （含 RBAC 自举与通知模板）。
2. 生成 BCrypt 口令哈希（成本 10，Spring 接受 $2a/$2b/$2y 前缀）：

        docker run --rm httpd:2.4-alpine \
          htpasswd -bnBC 10 "" 'YourStrongPass' | tr -d ':\n' 
3. 写入首个管理员（SQL 只执行一次，注意替换哈希与邮箱）：

        INSERT INTO users (id, email, password_hash, display_name, status, created_at, updated_at)
        VALUES (gen_random_uuid(), 'ops@example.com', '<bcrypt-hash>', '运维管理员',
                'ACTIVE', now(), now());
        INSERT INTO user_roles (user_id, role_id)
        SELECT u.id, r.id FROM users u, roles r
        WHERE u.email = 'ops@example.com' AND r.code IN ('ADMIN', 'PLATFORM_ADMIN');

4. 通过网关登录，确认管理台各页面可用、系统服务页可读。
5. 后续账号一律走管理台创建，不再直接写库。

### 5.4 网关压测基线

仓库自带轻量压测脚本（Node 内置 fetch，无需额外工具）：

    node scripts/load-smoke.mjs http://127.0.0.1:8080 \
      /platform-api/v1/system/environment 1000 50

本机基线（2026-12-16，单网关、无认证端点）：1000 请求并发 50，
0 错误，约 1983 rps，p50 19.9ms / p95 54.2ms / p99 85.7ms。

说明：该基线只覆盖网关自身转发与序列化，不含数据库与下游服务；
上线前应在目标环境对登录、目录查询与结账支付路径做同等压测。

## 6. 健康检查

1. 所有服务准备就绪探针：`/actuator/health/liveness`、`/actuator/health/readiness`。
2. 就绪组包含数据库；支付、通知、Webhook、账单与订阅还包含 Rabbit。
3. 网关聚合 `/platform-api/v1/system/services`，Prometheus 抓取 11 个目标。
   网关还提供 `/platform-api/v1/system/queues`，从管理接口读取 `barezen.*` 队列
   的消息数、消费者数与死信标记；管理接口不可用时页面标记为不可用，不影响服务状态。
4. Prometheus 加载 `prometheus/alerts.yml`：服务不可用、5xx 比例超过 5%、
   P95 延迟超过 1 秒、JVM 堆使用超过 90%；支付与订阅服务的 Outbox 未发布数
   超过 100 条或最老未发布事件超过 10 分钟，Webhook 投递持续处于
   EXHAUSTED，以及通知死信队列持续积压时也会告警。
5. Grafana 预置「BareZen 概览」仪表盘：请求速率、5xx 速率、P95 延迟与堆使用。
6. 容器健康检查失败时 `docker compose up --wait` 会返回非零。

## 7. 生产清单

1. 使用独立的数据库密码与 JWT 密钥，启用 TLS。
2. 设置 `SPRING_PROFILES_ACTIVE=prod`，确认种子数据未加载。
3. 配置 CORS 白名单，禁止通配符。
4. 通过反向代理暴露网关，管理端口与业务端口不对外。
5. 配置日志收集与告警；死信用 `scripts/replay-dlq.py` 重放。
6. 关闭或替换日志通知渠道与手工支付渠道。生产 SMTP 必须启用 STARTTLS
   或 SSL：`BAREZEN_SMTP_STARTTLS=true`（默认）或显式开启 SSL；两者都关闭时
   通知服务在 prod 启动失败，不允许明文投递。
7. 运行 `./mvnw verify`、`pnpm lint`、`pnpm typecheck`、前端构建与端到端冒烟。

## 8. 反向代理与 TLS

网关只监听容器网络内的 8080，生产必须由反向代理终止 TLS。以 nginx 为例：

    server {
        listen 443 ssl;
        server_name api.example.com;

        ssl_certificate     /etc/letsencrypt/live/api.example.com/fullchain.pem;
        ssl_certificate_key /etc/letsencrypt/live/api.example.com/privkey.pem;

        location / {
            proxy_pass http://127.0.0.1:8080;
            proxy_set_header Host $host;
            proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
            proxy_set_header X-Forwarded-Proto $scheme;
            proxy_read_timeout 60s;
        }
    }

    server {
        listen 80;
        server_name api.example.com;
        return 301 https://$host$request_uri;
    }

1. 只把网关 8080 交给反向代理。不要代理管理端口 19090，也不要暴露
   PostgreSQL、RabbitMQ、Nacos、Prometheus 与 Grafana。
2. 把反向代理地址写入 `BAREZEN_GATEWAY_TRUSTED_PROXIES`（例如
   `127.0.0.1/32` 或代理所在网段，逗号分隔）。网关只接受受信代理转发的
   `X-Forwarded-For`，其他来源的同名头被忽略，防止伪造来源地址绕过限流。
3. 支付渠道回调地址（Stripe、支付宝、微信）必须指向同一个公网 HTTPS 域名；
   `BAREZEN_PLATFORM_API_BASE` 与 `BAREZEN_PLATFORM_DOCS_URL` 同步改为公网地址。
4. 前端静态站点由反向代理或对象存储单独提供，CORS 白名单只包含实际域名。
5. 证书续期后重载 nginx，网关不直接持有证书。

## 9. 已知限制

1. 未提供 Kubernetes 清单与 Helm Chart。
2. 未实现蓝绿发布、灰度与自动回滚。
3. 未实现数据库自动备份与灾难恢复演练。
4. Nacos 认证：生产覆盖文件挂载 `nacos-prod.properties` 并强制注入认证凭据；
   本地 dev 保持关闭，仅限隔离环境运行。
5. 订阅续期与过期、支付意图过期、退款重试与对账、通知回收、Webhook 重试使用
   `scheduler_locks` 数据库锁：默认 5 分钟租约，执行期间每 1/3 租约续租；
   锁表由各服务 Flyway 迁移创建，锁表不可访问会记录
   `barezen.scheduler.lock.failures` 并使四个服务的 readiness 变为 DOWN。
6. Webhook 投递耗尽后保留 EXHAUSTED 记录，默认 24 小时后由重试调度器自动
   重排重试（停用端点不自动重放），也可通过重试接口立即重放；
   `barezen.webhook.exhausted-replay-after-seconds` 可调整等待时长。
7. 通知死信队列由 `notification-dlq-replay` 调度任务自动重放：默认每 5 分钟
   按 `x-event-type` 发回业务交换机，`x-death` 累计达到 24 次后留在 DLQ 等待
   人工处理；可用 `scripts/replay-dlq.py` 重放死信。通知死信队列深度指标
   `barezen.notification.dlq.messages` 持续大于 0 时触发告警。
8. 订阅与支付 Outbox 派发、结账补偿对账不使用 `scheduler_locks`：Outbox
   通过条件更新原子认领（认领超时 2 分钟后可被其他实例接管），结账对账依赖
   会话与订阅的幂等路径补偿；多实例并发由各自的状态机与唯一约束兜底。
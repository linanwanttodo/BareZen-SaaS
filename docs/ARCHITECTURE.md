# 架构说明

BareZen-SaaS 由 Spring Boot 微服务、Vue 前端与本地基础设施组成。
每个业务服务拥有独立数据库，只通过 HTTP 契约和事件契约协作。

## 1. 服务与数据所有权

| 服务 | 数据库 | 已实现能力 |
|---|---|---|
| barezen-gateway | 无 | 显式路由、CORS、Trace 边界、令牌校验、服务状态聚合 |
| barezen-identity-service | identity_db | 用户、角色、登录、访问令牌与刷新令牌 |
| barezen-tenant-service | tenant_db | 租户、成员、开发者应用 |
| barezen-catalog-service | catalog_db | 产品、套餐、价格（按租户隔离） |
| barezen-subscription-service | subscription_db | 客户、结账会话、订阅生命周期、续费与托管结账 |
| barezen-payment-service | payment_db | 支付意图、确认、退款、Stripe、支付宝与微信支付 |
| barezen-billing-service | billing_db | 草稿、明细、finalize、付款登记、作废与订阅自动出账 |
| barezen-usage-service | usage_db | 计量、事件幂等写入与区间聚合 |
| barezen-entitlement-service | entitlement_db | 功能、套餐绑定、订阅自动授权、检查与消费 |
| barezen-webhook-service | webhook_db | 端点、签名投递、重试与自动补偿 |
| barezen-notification-service | notification_db | 通知模板、消息、日志与 SMTP 渠道发送 |

服务之间不共享表、实体或 Repository；跨服务只引用 ID。

## 1.1 目录归属

目录数据按租户隔离：产品、套餐与价格都记录 `tenant_id`，同一租户内产品编码
唯一，不同租户可以使用相同编码。平台自身使用的目录挂在平台保留租户
`00000000-0000-0000-0000-0000000000f1` 下，与第三方租户共用同一套表和接口，
但互不可见。跨租户访问按资源不存在处理。

## 2. 安全边界

1. 只有网关发布到宿主机，业务服务端口不映射。
2. 网关只接受显式路由，不启用服务发现动态代理。
3. `/internal-api/**` 没有网关路由，只在容器网络内可达。
4. 非 dev 环境认证开关必须为 true，CORS 白名单不能为空，对外地址不能是本机回环。
5. 访问令牌为 HMAC-SHA256 JWT，默认 15 分钟；刷新令牌默认 30 天，只保存哈希并轮换。
   网关校验后通过内部请求头传递调用者信息，并移除客户端伪造的同名头。
6. 服务信息接口只返回数据库产品、版本与目录名，不返回连接串或凭据。

## 3. 请求链路

    Browser -> Gateway -> 管理端路由（令牌校验） -> 服务内部接口

    Browser -> Gateway -> 公开登录路由 -> identity-service

    Gateway -> 各服务管理端口 -> 健康状态聚合（不返回实例信息）

## 4. 数据与迁移

1. 每个服务使用 Flyway 管理自己的 schema。
2. PostgreSQL 初始化脚本创建 10 个库与 10 个用户，并把库所有权交给服务用户。
3. 开发种子数据放在 `db/seed`，生产配置只加载 `db/migration`。
4. 金额统一使用最小货币单位（分）的整数。
5. 支付成功与订阅生命周期事件先写入各自的 Outbox 表，再由调度器投递到
   `barezen.events`；Webhook 服务按租户端点投递，通知服务按客户邮箱发送回执，
   账单服务按订阅周期生成账单，各消费者拥有独立队列与死信队列。

## 5. 可观测性

1. 所有服务暴露 `health,info,prometheus`，管理端口 19090。
2. Prometheus 抓取 11 个目标；Grafana 预置数据源。
3. Trace Context 默认不信任外部 `traceparent`，服务只使用网关或内部代理传入的链路。
4. 日志通过 Logback 转换器脱敏密码、令牌、JDBC 连接串与卡号字段。

## 6. 下一步

十个业务服务的核心闭环已经落地，托管结账、事件消费、自动出账与 SMTP 渠道已可用。
后续工作集中在真实支付渠道、分页与查询能力、Outbox 补偿，以及在生产环境下用真实密钥复核认证边界。

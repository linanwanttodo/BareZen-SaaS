# 第 185 步：账单、支付、订阅补 PostgreSQL 迁移集成测试

审计 A-032：billing、payment、subscription 三个核心服务的 API 测试都关闭
Flyway 并用 H2 由 JPA 建表，生产迁移脚本从未在 PostgreSQL 上执行；
部分唯一索引、租户内唯一约束、计数器种子与锁表都可能在部署时才暴露问题。
只有 identity、catalog、webhook 三个模块有 `*MigrationPostgresIT`。

## 1. 修复

1. 三个服务 `pom.xml` 增加 Testcontainers `testcontainers-junit-jupiter` 与
   `testcontainers-postgresql` 测试依赖。
2. 新增三个 `*MigrationPostgresIT`（PostgreSQL 16 容器，无 Docker 自动跳过），
   直接读取源目录 `db/migration` 执行全量迁移并校验：
   - `BillingMigrationPostgresIT`：6 个脚本；`uk_invoices_subscription_period`
     与 `uk_invoices_refunded_refund_id` 为部分唯一索引；`invoice_counters`
     预置 2020-2040 共 252 行，202601 初始值为 1；重复迁移 0 个脚本。
   - `PaymentMigrationPostgresIT`：12 个脚本；`uk_payment_intents_tenant_key`、
     `uk_refunds_tenant_idempotency` 唯一索引存在；渠道引用与 Outbox 到期索引为
     部分索引；旧的 `payment_intents_idempotency_key_key` 与
     `refunds_idempotency_key_key` 全局唯一约束已删除；`refunds.tenant_id`
     非空；重复迁移 0 个脚本。
   - `SubscriptionMigrationPostgresIT`：12 个脚本；结账对账游标索引
     `idx_checkout_sessions_reconcile`、Outbox 部分索引、订阅状态索引、事件查询
     索引与 `scheduler_locks` 表存在；重复迁移 0 个脚本。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-billing-service,backend/services/barezen-payment-service,backend/services/barezen-subscription-service verify

结果：billing 57 个单元 + 1 个迁移 IT、payment 106 个单元 + 1 个迁移 IT、
subscription 87 个单元 + 1 个迁移 IT，全部通过。

## 3. 文件

    backend/services/barezen-billing-service/pom.xml
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/BillingMigrationPostgresIT.java
    backend/services/barezen-payment-service/pom.xml
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentMigrationPostgresIT.java
    backend/services/barezen-subscription-service/pom.xml
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionMigrationPostgresIT.java

## 4. 对应提交

- test: 账单支付订阅补 PostgreSQL 迁移集成测试

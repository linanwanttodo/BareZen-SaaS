# 第 111 步：上线工程加固

第 110 步补齐注册闭环后，本步处理上线体检遗留的三项工程问题：开放 API 限流
分桶哈希碰撞、支付幂等键跨租户抢占、目录与 Webhook 迁移缺少真实数据库覆盖。

## 1. 限流分桶改用密钥哈希

开放 API 限流的 Key 桶原来用 `String.hashCode()` 的十六进制作键：不同 Key
哈希碰撞时会共享同一个桶，互相挤占每分钟配额。改为 Key 的 SHA-256 十六进制，
碰撞概率可忽略，内存中也不再保留明文 Key。单实例内存实现与多实例限制不变。

## 2. 支付幂等键改为租户内唯一

`payment_intents.idempotency_key` 原来全局唯一：租户 A 可以用租户 B 的幂等键
抢占创建，制造 409。修复：

1. 迁移 V9 删除全局唯一约束，改为 `(tenant_id, idempotency_key)` 唯一索引；
   实体上的列级 `unique = true` 同步移除，JPA 建表与迁移保持一致。
2. 创建、并发回查、按键查询全部携带租户；管理端
   `GET /admin-api/v1/payments/intents?idempotencyKey=` 增加 `tenantId` 必填参数。
3. 不同租户使用同一幂等键各自创建意图；同租户重复调用仍按幂等返回已有记录。

退款幂等键仍是全局唯一：退款挂在支付意图下，跨租户抢占需要先持有他人意图
ID，风险较低；后续如需收紧再单独迁移。

## 3. 目录与 Webhook 迁移补真实数据库用例

两个服务的单元测试都关闭 Flyway，Postgres 方言 DDL 此前只在部署时验证：

1. catalog 增加 `CatalogMigrationPostgresIT`：迁移在真实 PostgreSQL 执行
   V1/V3/V4 共 3 个脚本，断言 `idx_prices_plan_active` 部分唯一索引存在、
   生产迁移不预置价格、重复执行为空操作；迁移与种子合并路径共 4 个脚本。
2. webhook 增加 `WebhookMigrationPostgresIT`：V1/V2/V3/V4 共 4 个脚本，
   断言 `uk_webhook_deliveries_endpoint_event` 唯一约束与
   `idx_webhook_endpoints_tenant` 索引存在，重复执行为空操作。
3. 两个服务 pom 增加 Testcontainers 测试依赖；无 Docker 环境自动跳过。

## 4. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/ApiKeyRateLimiter.java

    backend/services/barezen-payment-service/src/main/resources/db/migration/V9__payment_idempotency_scope.sql
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/intent/PaymentIntentEntity.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/intent/PaymentIntentRepository.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/ReadCommittedQueries.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/InternalPaymentController.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentApiTest.java

    backend/services/barezen-catalog-service/pom.xml
    backend/services/barezen-catalog-service/src/test/java/com/barezen/saas/catalog/CatalogMigrationPostgresIT.java
    backend/services/barezen-webhook-service/pom.xml
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookMigrationPostgresIT.java

## 5. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/gateway/barezen-gateway -am test
    ./mvnw -o -pl backend/services/barezen-payment-service -am test
    ./mvnw -o -pl backend/services/barezen-catalog-service,backend/services/barezen-webhook-service -am verify

结果：

    gateway  84 个测试，0 失败
    payment  91 个测试，0 失败（新增跨租户同幂等键用例）
    catalog  37 个单元 + 2 个迁移 IT，0 失败
    webhook  45 个单元 + 1 个迁移 IT，0 失败

迁移 IT 在真实 PostgreSQL 16 容器中执行；全量 verify 见教程提交前的记录。

## 6. 已知限制

1. 退款幂等键仍为全局唯一，见第 2 节说明。
2. 限流与 Nonce 去重仍是单实例内存实现，多实例部署需要共享存储。
3. 迁移 IT 依赖 Docker；无 Docker 的环境自动跳过，与身份服务迁移 IT 行为一致。

## 对应提交

| 提交 | 说明 |
|---|---|
| c36476a | fix: 开放 API 限流按密钥哈希分桶 |
| 4ba32a2 | fix: 支付幂等键改为租户内唯一 |
| 0711eb1 | test: 目录与 Webhook 迁移补真实数据库用例 |
| （本教程提交） | docs: 补充上线工程加固教程 |
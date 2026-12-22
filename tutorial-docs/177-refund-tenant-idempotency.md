# 第 177 步：退款幂等键改为租户内唯一

审计 A-042 / M-6：`refunds.idempotency_key` 是全局唯一约束，退款表也没有
`tenant_id`。两个租户使用相同的调用方幂等键时，后到的租户会被判为冲突；
恶意租户还可以用常见键抢占其他租户的退款幂等键，形成跨租户拒绝服务。

## 1. 修复

1. 迁移 `V12__refund_tenant_scope.sql`：
   - 增加 `tenant_id` 列，按 `payment_intent_id` 从 `payment_intents` 回填历史数据，
     然后设为 NOT NULL；
   - 删除 V1 的 `refunds_idempotency_key_key` 全局唯一约束；
   - 建立唯一索引 `uk_refunds_tenant_idempotency (tenant_id, idempotency_key)`，
     以及 `(tenant_id, payment_intent_id)` 查询索引。
2. `RefundEntity` 增加 `tenantId`，`idempotency_key` 去掉列级唯一，
   表级唯一约束改为 `(tenant_id, idempotency_key)`，与迁移保持一致。
3. `RefundRepository` 改为 `findByTenantIdAndIdempotencyKey`；
   `RefundStateService.reserve` 从已锁定的支付意图取 `tenantId` 查询幂等记录，
   新建退款时写入该租户 ID。

## 2. 测试

1. `RefundStateServiceTest` 的幂等查询桩改为按租户查询，意图桩补齐 `tenantId`。
2. `PaymentApiTest` 新增 `sameRefundIdempotencyKeyIsScopedByTenant`：
   两个不同租户的已确认支付使用同一个幂等键，各自创建退款并返回不同的退款 ID。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-payment-service test

payment 106 个测试全部通过。另在 PostgreSQL 16 容器按顺序执行全部 12 个迁移
脚本成功：`refunds.tenant_id` 存在，`uk_refunds_tenant_idempotency` 唯一索引
存在，旧的 `refunds_idempotency_key_key` 约束已删除。

## 4. 文件

    backend/services/barezen-payment-service/src/main/resources/db/migration/V12__refund_tenant_scope.sql
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/refund/RefundEntity.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/refund/RefundRepository.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/RefundStateService.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/service/RefundStateServiceTest.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentApiTest.java

## 5. 对应提交

- fix: 退款幂等键改为租户内唯一

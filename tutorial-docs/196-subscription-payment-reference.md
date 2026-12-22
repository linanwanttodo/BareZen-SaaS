# 第 196 步：订阅侧全局占用支付引用

审计 A-006 / A-009 残留：结账完成与续费后调用支付服务 `linkSubscription` 失败
只记日志，支付意图的 `subscriptionId` 仍为空；虽然续费前新增了
`claimForRenewal`，但同一支付引用仍可能被另一订阅再次使用，或被退化为
「一次付款续多个订阅」。只依赖跨服务关联不足以在关联失败时兜底。

## 1. 改动

1. 新增迁移 `V14__subscription_payment_references.sql`：
   - 建表 `subscription_payment_references(payment_reference PK, tenant_id,
     subscription_id, created_at)`，以支付引用全局主键保证唯一占用；
   - 从 `subscriptions.last_payment_reference` 与
     `renewed_payment_references` 回填历史已使用引用。
2. 新增实体与仓储 `SubscriptionPaymentReferenceEntity` /
   `SubscriptionPaymentReferenceRepository`。
3. `SubscriptionService`：
   - `completeCheckoutSession` 在创建订阅的同一事务内占用支付引用；
   - `renewSubscription` 在顺延周期前占用支付引用；
   - 引用已存在或并发插入触发唯一约束时抛出 409 `COMMON_CONFLICT`，
     事务整体回滚（订阅、会话状态、周期顺延都不落库）；
   - 同一订阅的重放（会话已完成、`lastPaymentReference` 相同）仍保持幂等。
4. 测试：`SubscriptionApiTest` 新增用例验证同一支付引用不能完成第二张结账
   会话（被拒会话保持 OPEN）、已用于结账的引用不能给另一订阅续费、同订阅重放
   仍幂等；`SubscriptionMigrationPostgresIT` 更新为 13 个迁移脚本并校验占用表
   与索引存在。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-subscription-service verify

结果：89 个单元测试 + 1 个 PostgreSQL 迁移集成测试，全部通过。

## 3. 文件

    backend/services/barezen-subscription-service/src/main/resources/db/migration/V14__subscription_payment_references.sql
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/subscription/SubscriptionPaymentReferenceEntity.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/subscription/SubscriptionPaymentReferenceRepository.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionService.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionApiTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionMigrationPostgresIT.java

## 4. 对应提交

- fix: 订阅侧全局占用支付引用防止重复使用

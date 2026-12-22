# 第 171 步：订阅事件游标与业务处理同事务

承接第 160、161 步。顺序游标原先在监听器入口由 `SubscriptionEventOrdering.accept`
单独提交事务：业务处理（权益授予/撤销、账单生成）失败后消息进入重试，
第二次投递看到游标已经等于当前 `updatedAt`，被误判为过期事件丢弃并确认，
权益和账单因此永久丢失。

## 1. 修复

1. 权益与账单两个 `SubscriptionEventOrdering` 改为 `acceptAndRun`：
   在同一 `@Transactional` 中检查游标、推进游标并执行回调业务；
   业务抛出异常时事务回滚，游标一起回滚，重试仍会被接受。
2. 游标读取改为 `findByIdForUpdate` 悲观锁，同一订阅的并发事件串行判定。
3. 重复约束回查确认已处理过的事件，通过 `markProcessed` 在独立事务补记游标。
4. 监听器只在业务回调中执行授予/撤销或出账；过期事件记录日志后忽略。

## 2. 验证

    ./mvnw -o -B -pl backend/services/barezen-entitlement-service,backend/services/barezen-billing-service test

billing 56 个测试、entitlement 61 个测试全部通过。新增
`SubscriptionEventOrderingTest`：业务失败后游标回滚且可重试成功；
重复与旧事件被拒绝；缺少时间戳的旧事件保持兼容。

## 3. 文件

    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/messaging/SubscriptionEventOrdering.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/messaging/SubscriptionEventCursorRepository.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/messaging/SubscriptionEntitlementListener.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/messaging/SubscriptionEntitlementListenerTest.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/messaging/SubscriptionEventOrderingTest.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/messaging/SubscriptionEventOrdering.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/messaging/SubscriptionEventCursorRepository.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/messaging/SubscriptionInvoiceListener.java
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/messaging/SubscriptionInvoiceListenerTest.java
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/messaging/SubscriptionEventOrderingTest.java

## 4. 对应提交

- fix: 订阅事件游标与业务处理同事务

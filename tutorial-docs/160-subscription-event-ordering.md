# 第 160 步：订阅事件按时间收敛，迟到事件丢弃

上线审计 P1（消息可靠性第 2 条）：事件不保证聚合内顺序，迟到的 CREATED
可以让已取消订阅重新获得权益。

## 1. 修复

1. 订阅事件载荷增加 `updatedAt`（订阅最后一次变更时间）；
2. 权益服务新增 `subscription_event_cursors(subscription_id, updated_at)`
   与 `SubscriptionEventOrdering`：只接受时间戳更新的时间；
   等于或更旧的事件直接丢弃并记录日志；旧版事件（无时间戳）保持兼容；
3. `SubscriptionEntitlementListener` 在业务处理前先做顺序判定。

## 2. 验证

订阅与权益模块测试全绿。新增用例：顺序拒绝时权益服务零交互
（迟到事件不会授予）。

## 3. 已知剩余

账单服务的事件消费尚未接入同一游标；退款事件无 updatedAt 字段。

## 4. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/messaging/SubscriptionEventPublisher.java
    backend/services/barezen-entitlement-service/src/main/resources/db/migration/V9__subscription_event_cursor.sql
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/messaging/SubscriptionEventCursor.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/messaging/SubscriptionEventCursorRepository.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/messaging/SubscriptionEventOrdering.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/messaging/SubscriptionEntitlementListener.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/messaging/SubscriptionEntitlementListenerTest.java

## 5. 对应提交

- fix: 订阅事件按时间收敛并丢弃迟到事件
- docs: 补充订阅事件顺序教程

# 第 161 步：账单消费同样按事件时间收敛

补齐第 160 步：账单服务对 CREATED/RENEWED 生成 PAID 账单，迟到的 CREATED
在订阅取消后仍会出账。

## 1. 修复

1. 迁移 `V6__billing_event_cursor.sql` 建立订阅事件游标；
2. 账单服务复制同一 `SubscriptionEventOrdering`（只前进不后退）；
3. `SubscriptionInvoiceListener` 在生成账单前判定：过期事件记录日志并跳过。

## 2. 验证

billing 模块测试全绿；新增用例：顺序拒绝时账单服务零交互。

## 3. 文件

    backend/services/barezen-billing-service/src/main/resources/db/migration/V6__billing_event_cursor.sql
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/messaging/SubscriptionEventCursor.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/messaging/SubscriptionEventCursorRepository.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/messaging/SubscriptionEventOrdering.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/messaging/SubscriptionInvoiceListener.java
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/messaging/SubscriptionInvoiceListenerTest.java

## 4. 对应提交

- fix: 账单消费按事件时间收敛
- docs: 补充账单事件顺序教程

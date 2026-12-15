# 第 136 步：Outbox 失败不再冻结一年

上线审计 P1（消息可靠性第 1 条）：Outbox 投递失败 10 次后把下次重试设到
一年后，队列短暂中断即导致事件被静默冻结（账单、权益、Webhook 全部缺失）。

## 1. 修复

支付与订阅两个 dispatcher：

1. 超过重试上限后不再写「365 天后」，改为最长退避 30 分钟
   （`MAX_BACKOFF_SECONDS = 1800`），队列恢复后事件仍会继续投递；
2. 每次都记录 ERROR 日志（含尝试次数与间隔），便于告警与排查；
3. 未超上限的指数退避（1..60 秒）保持不变。

## 2. 验证

    ./mvnw -o -B -pl backend/services/barezen-payment-service,backend/services/barezen-subscription-service test

两个模块测试全绿。新增用例：第 10 次失败时 reschedule 的间隔约为 1800 秒，
而不是一年。

## 3. 文件

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/outbox/PaymentOutboxDispatcher.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/outbox/SubscriptionOutboxDispatcher.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/outbox/PaymentOutboxDispatcherTest.java

## 4. 对应提交

- fix: Outbox 失败改为最长间隔重试
- docs: 补充 Outbox 退避教程

# 第 155 步：Outbox 投递计数指标

上线审计 P1（消息可靠性第 1 条后半）：Outbox 没有可观测指标，积压与失败
只能靠日志。

## 1. 修复

支付与订阅 dispatcher 注入 `MeterRegistry`，新增两个计数器：

- `barezen.outbox.published{service=payment|subscription}`：投递成功；
- `barezen.outbox.failed{service=...}`：投递失败（与重试次数无关，按事件计）。

可在 Grafana/Prometheus 直接按 service 维度做速率与告警。

## 2. 验证

两个模块测试全绿（测试构造器补充 SimpleMeterRegistry）。

## 3. 文件

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/outbox/PaymentOutboxDispatcher.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/outbox/SubscriptionOutboxDispatcher.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/outbox/PaymentOutboxDispatcherTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/outbox/SubscriptionOutboxDispatcherTest.java

## 4. 对应提交

- feat: Outbox 投递计数指标
- docs: 补充 Outbox 指标教程

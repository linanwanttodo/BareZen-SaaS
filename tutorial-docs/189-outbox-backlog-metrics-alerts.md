# 第 189 步：Outbox 积压指标与告警

审计 A-007 后半：支付与订阅 Outbox 已有成功/失败计数，但没有未发布数量与
最老未发布事件年龄指标，`alerts.yml` 也没有对应告警；消息队列故障时事件积压
只能靠翻日志发现。

## 1. 改动

1. 支付与订阅 `OutboxEventRepository` 各增加两个查询：
   - `countByPublishedAtIsNull()`：未发布事件总数；
   - `findOldestPendingCreatedAt()`：`min(createdAt)`，无积压时返回 null。
2. 两个 `*OutboxDispatcher` 在构造时注册 Gauge：
   - `barezen.outbox.pending{service=payment|subscription}`：未发布事件数；
   - `barezen.outbox.oldest_pending_age_seconds{service=...}`：当前时间与最老
     未发布事件创建时间之差（秒），无积压时为 0。
   Gauge 在抓取时读取数据库，反映真实积压而不是本实例本轮处理结果。
3. `infrastructure/prometheus/alerts.yml` 增加两条规则：
   - `BareZenOutboxPendingHigh`：未发布数持续 5 分钟超过 100 条，warning；
   - `BareZenOutboxOldestPendingHigh`：最老未发布事件持续 5 分钟超过 600 秒，
     critical。
4. 单元测试补充 Gauge 数值与无积压归零断言；支付 Outbox 并发集成测试在真实
   PostgreSQL 上验证积压数从 20 归零、年龄按数据库创建时间计算。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-payment-service,backend/services/barezen-subscription-service verify

结果：payment 107 个单元 + 5 个集成测试、subscription 88 个单元 + 1 个集成测试，
全部通过。

## 3. 文件

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/outbox/OutboxEventRepository.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/outbox/PaymentOutboxDispatcher.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/outbox/PaymentOutboxDispatcherTest.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentOutboxClaimConcurrencyIT.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/outbox/OutboxEventRepository.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/outbox/SubscriptionOutboxDispatcher.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/outbox/SubscriptionOutboxDispatcherTest.java
    infrastructure/prometheus/alerts.yml

## 4. 对应提交

- feat: Outbox 增加积压与最老未发布年龄指标告警

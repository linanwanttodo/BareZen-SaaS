# 第 190 步：Webhook 耗尽状态指标、告警与自动重放

审计 A-062：第 159 步已把重试退避改为 30 秒到 6 小时，但 EXHAUSTED 记录没有
指标与告警，也不能自动重放，只能人工逐条调用重试接口；接收方长时间故障后
事件仍会停在 EXHAUSTED。

## 1. 改动

1. `WebhookDeliveryRepository` 增加：
   - `countByStatus(String)`：按状态统计投递数量；
   - `findReplayableExhausted(cutoff, pageable)`：查询超过截止时间仍为
     EXHAUSTED 且端点仍为 ACTIVE 的投递，按更新时间升序；
   - `scheduleReplay(id, now)`：条件更新把 EXHAUSTED 重置为 RETRYING，
     尝试次数归零、清空错误并设置立即重试时间。
2. `WebhookService.replayExhaustedDeliveries(cutoff, limit)`：每批最多处理
   limit（上限 100）条，逐条条件更新，统计实际重放数量。
3. `WebhookRetryScheduler` 每轮先重放超过配置时长的 EXHAUSTED 投递，再执行
   到期重试；默认时长 24 小时，由
   `barezen.webhook.exhausted-replay-after-seconds` 配置。
4. 新增 `WebhookDeliveryMetrics`，注册
   `barezen.webhook.deliveries{status=PENDING|SENDING|RETRYING|EXHAUSTED}`
   Gauge，抓取时按状态统计。
5. `infrastructure/prometheus/alerts.yml` 增加 `BareZenWebhookExhausted`：
   EXHAUSTED 数量持续 10 分钟大于 0 时告警（warning）。
6. 测试补充：状态指标 Gauge 单元测试；接口测试验证未到截止时间不重放、
   到截止时间后重置为 RETRYING（次数归零、清空错误、设置下次重试时间），
   以及停用端点的 EXHAUSTED 记录不自动重放。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-webhook-service verify

结果：52 个单元测试 + 1 个迁移集成测试，全部通过。

## 3. 文件

    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/delivery/WebhookDeliveryRepository.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/delivery/WebhookRetryScheduler.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/delivery/WebhookDeliveryMetrics.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/service/WebhookService.java
    backend/services/barezen-webhook-service/src/main/resources/application.yml
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookApiTest.java
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/delivery/WebhookDeliveryMetricsTest.java
    infrastructure/prometheus/alerts.yml

## 4. 对应提交

- feat: Webhook 耗尽投递增加指标告警与自动重放

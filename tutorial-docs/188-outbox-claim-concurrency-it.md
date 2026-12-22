# 第 188 步：Outbox 认领与投递补 PostgreSQL 并发集成测试

审计 A-033：Outbox 调度器通过条件更新 `claim` 原子认领事件，避免多实例重复发布。
此前只有单实例流程测试，没有在真实 PostgreSQL 上验证两个调度实例同时扫描时
每条事件只投递一次，以及认领超时后的接管。

## 1. 改动

新增 `PaymentOutboxClaimConcurrencyIT`，用 Testcontainers 启动 PostgreSQL 16，
执行完整 Flyway 迁移后加载真实 `OutboxEventRepository`（无 Docker 自动跳过）。
测试内用 `RecordingRabbitTemplate` 覆盖 `convertAndSend`，记录每个事件 ID 的
投递次数与路由键，并立即完成 publisher confirm ack，不连接真实消息队列：

1. `concurrentDispatchersPublishEachEventExactlyOnce`：写入 20 条到期未发布的
   Outbox 事件，两个 `PaymentOutboxDispatcher` 实例在栅栏后同时扫描认领。
   投递时人为延迟 5 毫秒以制造认领竞争。断言 20 条事件各投递一次、路由键均为
   `payment.intent.succeeded`，数据库记录均已发布、认领已释放且重试次数为 0。
2. `staleClaimIsTakenOverAndPublishedOnce`：写入一条 `claimed_at` 为 3 分钟前
   （超过 2 分钟认领超时）的事件，调度器应接管并投递一次，随后标记已发布。

测试属性将定时任务的初始延迟调大，避免后台调度线程干扰手动触发的投递。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-payment-service verify

结果：106 个单元测试 + 5 个集成测试（迁移 IT、退款预占并发 2 个、Outbox 认领并发 2 个），
全部通过。

## 3. 文件

    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentOutboxClaimConcurrencyIT.java

## 4. 对应提交

- test: Outbox 认领补 PostgreSQL 并发集成测试

# 第 191 步：通知消费死信队列自动重放与积压告警

审计 A-063：通知消费者在线程内按 1/2/4/8 秒退避（约 15 秒）重试，耗尽后
拒绝进入 DLQ，之后没有自动重放，也没有积压指标与告警。订阅服务短时不可用
超过约 15 秒时，通知事件进入 DLQ 后不再自动处理。

## 1. 改动

1. 新增 `NotificationDlqReplayScheduler`（仅在事件消费开启时注册），使用
   `scheduler_locks` 任务名 `notification-dlq-replay`，默认每 5 分钟扫描四个
   通知 DLQ：支付成功、退款成功、退款失败、订阅创建。
2. 每条死信通过原始 channel 取出后：
   - 从 `x-event-type` 头确定原路由键（兼容 Java 客户端返回的 `LongString`），
     缺失时回退到 `x-death.routing-keys`，重新发布到 `barezen.events` 交换机，
     由原通知队列再次消费；
   - `x-death` 累计次数达到上限（默认 24，可配置
     `barezen.notification.dlq-max-replay-deaths`）或无法确定路由键时，保留
     元数据发回 DLQ 队尾，等待人工处理，避免阻塞其他消息；
   - 每轮每个队列最多检查 50 条，处理成功或轮转后确认原消息。
3. 注册 `barezen.notification.dlq.messages{queue,purpose}` Gauge，抓取时读取
   Rabbit 队列消息数；`infrastructure/prometheus/alerts.yml` 增加
   `BareZenNotificationDlqBacklog`：DLQ 消息数持续 10 分钟大于 0 时告警。
4. 新增单元测试覆盖按事件类型重发、达到上限轮转、缺失路由键轮转、空队列与
   Gauge；新增 `NotificationDlqReplayRabbitIT`（Testcontainers `rabbitmq:4.0.5`，
   无 Docker 自动跳过）验证真实 broker 上死信重放回消费队列、消息内容与事件
   类型头保持、DLQ 深度指标归零，以及达到上限的消息留在 DLQ。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-notification-service verify

结果：51 个单元测试 + 2 个 Rabbit 集成测试，全部通过。
（首次运行发现真实 broker 把长字符串头反序列化为 `LongString` 而非 `String`，
已按接口类型兼容并复测通过。）

## 3. 文件

    backend/services/barezen-notification-service/pom.xml
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/messaging/NotificationDlqReplayScheduler.java
    backend/services/barezen-notification-service/src/main/resources/application.yml
    backend/services/barezen-notification-service/src/test/java/com/barezen/saas/notification/messaging/NotificationDlqReplaySchedulerTest.java
    backend/services/barezen-notification-service/src/test/java/com/barezen/saas/notification/messaging/NotificationDlqReplayRabbitIT.java
    infrastructure/prometheus/alerts.yml

## 4. 对应提交

- feat: 通知死信队列自动重放并增加积压告警

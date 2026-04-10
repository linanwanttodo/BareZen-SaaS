# 第 54 步：退款失败通知

本步为 `payment.refund.failed` 增加客户通知：退款失败时发送 `refund-failed` 邮件，
让客户知道退款暂时未能完成，而不是静默失败。

## 1. 本步目标

1. 通知服务新增退款失败队列，订阅 `payment.refund.failed`。
2. 新增 `refund-failed` 模板与开发种子。
3. 按客户 ID 读取邮箱并校验租户与状态。
4. 按 `(tenant_id, event_id)` 幂等，重复事件不重复发信。
5. 模板缺失、客户不存在时跳过并记录日志。
6. 失败通知与退款成功回执互不影响。

## 2. 非目标

1. 不实现失败原因的客户可见细节，正文保持通用文案。
2. 不实现自动重试通知。
3. 不实现短信或站内信。
4. 不实现运营告警。

## 3. 新增或修改的文件

    backend/services/barezen-notification-service/
    ├── src/main/java/.../service/RefundFailureNotificationService.java
    ├── src/main/java/.../messaging/RefundFailedNotificationListener.java
    ├── src/main/java/.../messaging/NotificationMessagingConfiguration.java
    ├── src/main/resources/db/seed/V6__notification_refund_failed_seed.sql
    └── src/test/java/.../NotificationEventTest.java

## 4. 处理流程

1. 支付服务退款失败，独立事务写入 FAILED 退款并发布 `payment.refund.failed`。
2. 通知服务退款失败队列收到事件。
3. 校验租户、客户与模板。
4. 检查同一事件是否已生成消息。
5. 创建消息并立即发送，结果写入消息状态。
6. 重复事件由唯一索引与事件查询双重兜底。

## 5. 事件字段

使用字段：

- `tenantId`：事件租户。
- `data.customerId`：客户 ID。
- `data.refundId`、`data.paymentIntentId`、`data.amount`、`data.currency`。
- `data.error`：安全错误文案，仅进入 payload，不写入日志。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-notification-service -am test

## 7. 预期输出

通知模块 34 个测试通过，其中 `NotificationEventTest` 7 个。

## 8. 手工验证

1. 配置一个会失败的退款渠道，或直接向 RabbitMQ 发布一条
   `payment.refund.failed` 测试事件。
2. 查询通知消息，出现 `refund-failed` 且状态为 `SENT`。
3. 再次发布同一 `event_id`，消息数量不增加。

## 9. 设计取舍

1. 失败邮件只说明“暂时未能完成”，不暴露渠道错误码。
2. 复用统一事件幂等键，避免新增 inbox 表。
3. 与成功回执使用独立模板和队列，便于单独停用。
4. 通知失败不影响支付服务的主流程。

## 10. 已知限制

1. 没有任何失败重试或补偿，仍依赖 Outbox 与队列可靠性。
2. 失败原因不展示给客户。
3. 没有运营侧失败退款看板。
4. 不支持多语言与模板变量。

## 11. 对应提交

    feat: 发送退款失败通知
    9a5647d

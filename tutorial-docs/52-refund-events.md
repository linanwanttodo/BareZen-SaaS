# 第 52 步：退款事件与退款回执

本步把退款成功发布为领域事件：Webhook 可以订阅，通知服务向客户发送退款回执，
退款不再只停留在支付服务的数据库里。

## 1. 本步目标

1. 退款成功后写入 Outbox，发布 `payment.refund.succeeded`。
2. 事件包含支付意图、退款、租户、客户、退款金额、累计退款金额与币种。
3. Webhook 服务的支付队列改为 `payment.#`，同时接收支付成功与退款成功事件。
4. 通知服务新增退款事件队列，使用 `refund-receipt` 模板发送回执。
5. 退款通知按 `(tenant_id, event_id)` 幂等，重复事件不重复发信。
6. 手工验证支付成功与退款成功两条事件都能到达 Webhook 与通知。

## 2. 非目标

1. 不实现退款失败事件。
2. 不实现退款事件对账单与权益的冲正。
3. 不实现退款回执的多语言与模板变量。
4. 不实现退款通知的重发调度。

## 3. 事件结构

    {
      "event_type": "payment.refund.succeeded",
      "tenant_id": "...",
      "aggregate_type": "payment_refund",
      "data": {
        "paymentIntentId": "...",
        "refundId": "...",
        "tenantId": "...",
        "customerId": "...",
        "amount": 400,
        "refundedTotal": 400,
        "currency": "CNY"
      }
    }

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/java/.../messaging/PaymentEventPublisher.java
    └── src/main/java/.../service/PaymentService.java

    backend/services/barezen-webhook-service/
    ├── src/main/java/.../messaging/PaymentSucceededListener.java -> PaymentEventListener.java
    └── src/main/java/.../messaging/WebhookMessagingConfiguration.java

    backend/services/barezen-notification-service/
    ├── src/main/java/.../service/RefundReceiptService.java
    ├── src/main/java/.../messaging/RefundSucceededNotificationListener.java
    ├── src/main/java/.../messaging/NotificationMessagingConfiguration.java
    ├── src/main/resources/db/seed/V5__notification_refund_seed.sql
    └── src/test/java/.../NotificationEventTest.java

## 5. 处理流程

1. 退款接口调用渠道退款成功，写入退款记录并更新支付意图。
2. 同一事务内写入 Outbox 事件。
3. 调度器投递到 `barezen.events`，路由键 `payment.refund.succeeded`。
4. Webhook 支付事件队列使用 `payment.#` 接收全部支付事件，按端点订阅过滤。
5. 通知退款队列接收退款事件，按客户 ID 读取邮箱并发送回执。
6. 两者都按事件 ID 幂等，重复投递不会产生重复副作用。

## 6. 通配符说明

RabbitMQ Topic Exchange 中：

- `payment.*` 只匹配 `payment` 后一段，例如 `payment.refund`。
- `payment.#` 匹配 `payment` 后任意多段，例如 `payment.intent.succeeded`
  与 `payment.refund.succeeded`。

本次实际问题是 `payment.*` 无法匹配两段事件名，导致退款事件未进入队列；
已改为 `payment.#` 并通过实机投递验证。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service,backend/services/barezen-webhook-service,backend/services/barezen-notification-service -am test

## 8. 预期输出

- 支付模块 31 个测试通过。
- Webhook 模块 24 个测试通过。
- 通知模块 33 个测试通过。

## 9. 手工验证

1. 创建客户与 Webhook 端点，订阅支付成功与退款成功事件。
2. 创建 manual 支付意图并确认。
3. 对同一支付创建部分退款。
4. 查询通知消息，出现 `payment-receipt` 与 `refund-receipt`。
5. 查询 Webhook 投递，出现 `payment.intent.succeeded` 与
   `payment.refund.succeeded`。
6. 检查 RabbitMQ 绑定存在 `payment.#`。

## 10. 设计取舍

1. 退款事件复用支付 Outbox，不新增第二套投递机制。
2. Webhook 使用一个队列接收全部支付事件，按端点订阅过滤。
3. 通知服务为退款单独建队列，故障隔离。
4. 退款回执使用独立模板，避免与支付回执混淆。

## 11. 已知限制

1. 退款失败没有事件，也没有通知。
2. 退款事件不冲正账单与权益。
3. 退款回执不区分全额与部分退款的文案。
4. Webhook 端点仍需在创建时显式订阅退款事件。

## 12. 对应提交

    feat: 发布退款事件并发送回执
    c12d342

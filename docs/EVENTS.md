# 领域事件

平台使用 RabbitMQ Topic Exchange 发布领域事件。事件在业务事务提交后发送，
消费端按事件标识幂等处理，失败进入各自的死信队列。

## 1. 拓扑

    barezen.events (topic, durable)
      ├── payment.intent.succeeded
      │     ├── barezen.webhook-service.payment-succeeded（绑定 payment.#）
      │     └── barezen.notification-service.payment-succeeded
      ├── payment.refund.succeeded
      │     ├── barezen.webhook-service.payment-succeeded（绑定 payment.#）
      │     └── barezen.notification-service.refund-succeeded
      ├── payment.refund.failed
      │     ├── barezen.webhook-service.payment-succeeded（绑定 payment.#）
      │     └── barezen.notification-service.refund-failed
      └── subscription.subscription.*
            ├── barezen.webhook-service.subscription-events
            ├── barezen.billing-service.subscription-invoices
            ├── barezen.notification-service.subscription-created
            └── barezen.entitlement-service.subscription-entitlements

    barezen.events.dlx (topic, durable)
      └── <consumer>.dlq

每个消费者拥有独立队列，队列名格式 `barezen.<service>.<purpose>`，
死信队列追加 `.dlq`，保留 14 天。

## 2. 事件信封

所有事件共享统一结构，字段使用蛇形命名：

```json
{
  "event_id": "0f0c9f4e-7a9c-4c1e-9a2b-1c3d4e5f6071",
  "event_type": "payment.intent.succeeded",
  "event_version": 1,
  "occurred_at": "2026-11-28T00:00:00Z",
  "producer": "barezen-payment-service",
  "tenant_id": "11111111-1111-1111-1111-111111111111",
  "aggregate_type": "payment_intent",
  "aggregate_id": "22222222-2222-2222-2222-222222222222",
  "trace_id": null,
  "trace_parent": null,
  "data": {}
}
```

`data` 不包含密码、令牌、支付卡号或完整个人敏感信息。

## 3. 支付成功

| 字段 | 说明 |
|---|---|
| `event_type` | `payment.intent.succeeded` |
| `producer` | barezen-payment-service |
| `data.paymentIntentId` | 支付意图 ID |
| `data.tenantId` | 租户 ID |
| `data.customerId` | 客户 ID |
| `data.subscriptionId` | 订阅 ID，可为空 |
| `data.amount` | 金额，最小货币单位 |
| `data.currency` | 币种 |

消费者：

1. Webhook 服务按租户活跃端点投递，签名覆盖时间戳、事件 ID、事件类型与 payload。
2. 通知服务按客户 ID 查询邮箱，使用 `payment-receipt` 模板发送回执。

## 4. 退款成功

| 字段 | 说明 |
|---|---|
| `data.refundId` | 退款 ID |
| `data.paymentIntentId` | 支付意图 ID |
| `data.amount` | 本次退款金额 |
| `data.refundedTotal` | 累计退款金额 |
| `data.currency` | 币种 |

消费者：Webhook 服务按端点订阅投递；通知服务发送 `refund-receipt` 回执；
权益服务在 `fullRefund=true` 时撤销客户当前 ACTIVE 权益；
账单服务在 `fullRefund=true` 时把匹配的 PAID 账单标记为 REFUNDED。

## 5. 订阅生命周期

| 事件 | 说明 |
|---|---|
| `subscription.subscription.created` | 结账完成，创建订阅 |
| `subscription.subscription.cancel_scheduled` | 计划周期末取消 |
| `subscription.subscription.canceled` | 立即取消或周期末执行取消 |
| `subscription.subscription.resumed` | 撤销周期末取消 |
| `subscription.subscription.renewed` | 支付后顺延周期 |
| `subscription.subscription.past_due` | 周期结束未续费（含试用到期） |
| `subscription.subscription.paused` | ACTIVE 订阅暂停，周期冻结 |
| `subscription.subscription.expired` | PAST_DUE 超过宽限期（默认 14 天） |

`data` 字段：

| 字段 | 说明 |
|---|---|
| `subscriptionId` | 订阅 ID |
| `tenantId` | 租户 ID |
| `customerId` | 客户 ID |
| `planId` | 套餐 ID |
| `priceId` | 价格 ID |
| `status` | 订阅状态 |
| `currentPeriodStart` | 周期开始 |
| `currentPeriodEnd` | 周期结束 |
| `detail` | 可选补充说明 |

消费者：

1. Webhook 服务按端点订阅过滤后投递。
2. 账单服务按目录价格生成首期或续费账单，并登记为已付款。
3. 通知服务按客户邮箱发送欢迎邮件。
4. 权益服务按套餐功能授予当前周期权益。

退款事件消费者：

1. 通知服务发送退款成功或失败回执。
2. Webhook 服务按端点投递。
3. 权益服务在 `fullRefund=true` 时撤销客户当前 ACTIVE 权益；
账单服务在 `fullRefund=true` 时把匹配的 PAID 账单标记为 REFUNDED。
4. 权益服务按套餐功能授予当前周期权益。

## 6. 消费约定

1. 事件格式错误直接拒绝并进入死信队列，不在本地无限重投。
2. 业务跳过（模板缺失、商品停用、客户不存在）记录日志后确认。
3. 依赖服务不可用时按可恢复失败处理，由死信队列保留现场。
4. 消费端必须按 `event_id` 去重；通知消息以 `(tenant_id, event_id)` 唯一，
   Webhook 以 `(endpoint_id, event_id)` 唯一。
5. 订阅终止事件（canceled/expired/paused）必须携带 `data.subscriptionId`，
   权益消费端据此按订阅精确撤销；缺失按消息缺陷进死信告警，
   不做按客户全量撤销。
6. 支付与订阅事件先写 Outbox 再投递，broker 故障不会丢失事件；
   投递语义为至少一次，消费端按事件 ID 去重。
7. 死信现场依赖 broker 自动追加的 `x-death`（来源队列、exchange、路由键、原因、
   次数、时间）与发布时写入的 `x-event-id`、`x-event-type`、`x-trace-id` 定位与重放；
   消息头不再包含 `x-failure-code` 等自定义失败字段。
8. 通知服务的死信队列由 `NotificationDlqReplayScheduler` 自动重放：默认每 5 分钟
   按 `x-event-type`（缺失时回退 `x-death.routing-keys`）发回 `barezen.events`，
   保留 `x-death` 累计次数；累计达到 24 次的消息留在 DLQ 并轮转到队尾，由
   DLQ 深度指标告警。人工重放使用 `scripts/replay-dlq.py`，保留元数据头并
   剔除 `x-death`。

## 7. 未发布的事件

以下能力尚未发布领域事件，接入时需要新增事件类型与消费者：

1. 账单作废。
2. 用量阈值与配额耗尽。
3. 账单逾期与催收。
4. 通知发送失败与退信。

退款成功事件已发布，见第 4 节 `payment.refund.succeeded`；账单作废目前不发布事件。
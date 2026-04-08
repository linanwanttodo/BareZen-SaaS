# 第 53 步：退款失败记录与事件

本步补上退款失败路径：渠道退款异常时用独立事务保存失败记录，
发布 `payment.refund.failed`，并允许使用同一幂等键重试。

## 1. 本步目标

1. 退款表新增 `last_error` 字段，只保存安全错误文案。
2. 渠道退款异常时回滚主事务，但用独立事务写入 FAILED 退款记录。
3. 发布 `payment.refund.failed` 事件，Webhook 可以订阅。
4. 同一幂等键再次请求时，FAILED 退款允许重新调用渠道。
5. 重试成功后更新原退款记录为 SUCCEEDED，并清空失败原因。
6. 渠道异常返回 503，不产生成功的本地退款记录。

## 2. 非目标

1. 不实现失败退款的自动重试调度。
2. 不实现退款失败回执邮件。
3. 不实现渠道失败码映射与分类。
4. 不实现人工审批后重放。

## 3. 数据变化

    ALTER TABLE refunds ADD COLUMN last_error varchar(300);

失败记录字段：

- `status=FAILED`
- `last_error` 为渠道异常或安全提示
- 金额、幂等键、原因与原请求一致

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/resources/db/migration/V4__refund_failure.sql
    ├── src/main/java/.../refund/RefundEntity.java
    ├── src/main/java/.../service/RefundFailureRecorder.java
    ├── src/main/java/.../service/PaymentService.java
    └── src/main/java/.../messaging/PaymentEventPublisher.java

## 5. 处理流程

1. 创建退款时锁定支付意图并校验可退金额。
2. 若同幂等键已有 SUCCEEDED 退款，直接返回。
3. 若已有 FAILED 退款，复用该记录重试渠道。
4. 调用渠道退款。
5. 成功：更新记录为 SUCCEEDED，清空错误，发布退款成功事件。
6. 失败：独立事务写入/更新 FAILED 记录与失败事件，然后回滚主事务并返回 503。

## 6. 失败事件

    {
      "event_type": "payment.refund.failed",
      "aggregate_type": "payment_refund",
      "data": {
        "paymentIntentId": "...",
        "refundId": "...",
        "tenantId": "...",
        "customerId": "...",
        "amount": 400,
        "currency": "CNY",
        "error": "渠道退款失败"
      }
    }

Webhook 服务的支付队列绑定 `payment.#`，会自动接收失败事件；
端点需要在 `events` 中显式包含 `payment.refund.failed`。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service -am test

## 8. 预期输出

支付模块 32 个测试通过，全量 `./mvnw verify` 为 BUILD SUCCESS。

## 9. 手工验证

1. 配置一个不可用的渠道（例如未配置密钥的 Stripe）。
2. 创建并成功确认支付意图。
3. 发起退款，返回 503。
4. 查询退款表，存在 `status=FAILED` 与 `last_error`。
5. 查询 Outbox，存在 `payment.refund.failed`。
6. 修复渠道配置后使用同一幂等键重试，记录变为 SUCCEEDED，错误清空。

## 10. 设计取舍

1. 失败记录必须独立事务，否则主事务回滚会一起丢掉。
2. 失败原因只保存安全文案，不保存渠道响应体。
3. 复用 FAILED 记录而不是新建，保证幂等键唯一。
4. 失败事件走同一 Outbox，不额外引入投递机制。

## 11. 已知限制

1. 没有自动重试，必须由调用方使用同一幂等键重试。
2. 渠道失败码没有结构化保存。
3. 退款失败不发送客户通知。
4. 没有失败退款的运营看板。

## 12. 对应提交

    feat: 记录退款失败并发布失败事件
    099ed0c

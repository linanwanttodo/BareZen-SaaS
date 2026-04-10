# 第 55 步：失败退款重试

本步为 FAILED 退款增加显式重试接口：复用原退款金额、原因与幂等键，
重新调用渠道退款，成功后将原记录更新为 SUCCEEDED。

## 1. 本步目标

1. 新增 `POST /admin-api/v1/payments/refunds/{id}/retry`。
2. 只有 FAILED 退款允许重试。
3. 复用原幂等键，不创建新的退款记录。
4. 重试成功更新原记录、清空失败原因并发布退款成功事件。
5. 重试仍失败时更新失败原因并发布失败事件。
6. 退款视图返回 `lastError`，管理端可以看到失败原因。
7. 未知退款返回 404，非失败退款返回 409。

## 2. 非目标

1. 不实现自动重试调度。
2. 不实现重试次数上限与退避。
3. 不实现批量重试。
4. 不实现管理端按钮；当前通过接口重试。

## 3. 接口

    POST /admin-api/v1/payments/refunds/{refundId}/retry

成功返回退款视图：

    {
      "id": "...",
      "paymentIntentId": "...",
      "amount": 300,
      "status": "SUCCEEDED",
      "reason": "retry",
      "lastError": null,
      "createdAt": "..."
    }

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/java/.../service/RefundRetryService.java
    ├── src/main/java/.../service/PaymentService.java        视图 lastError
    ├── src/main/java/.../web/RefundView.java
    ├── src/main/java/.../web/InternalPaymentController.java
    └── src/test/java/.../PaymentApiTest.java

    frontend/packages/shared-types/src/index.ts              RefundView.lastError

## 5. 处理流程

1. 按 ID 查询退款记录。
2. 不存在返回 404。
3. 状态不是 FAILED 返回 409。
4. 使用原支付意图、金额、原因与幂等键调用创建退款逻辑。
5. 创建退款逻辑发现同键 FAILED 记录后复用并重试渠道。
6. 成功更新记录并发布 `payment.refund.succeeded`。
7. 失败由独立事务记录并发布 `payment.refund.failed`。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service -am test

## 7. 预期输出

支付模块 33 个测试通过，全量 `./mvnw verify` 为 BUILD SUCCESS。

## 8. 手工验证

1. 人为制造一次渠道退款失败，记录退款 ID。
2. 查询退款，`status=FAILED`，`lastError` 非空。
3. 修复渠道配置。
4. 调用重试接口，返回 `SUCCEEDED`，`lastError` 为空。
5. 再次重试同一退款，返回 409。
6. 使用随机 ID 重试，返回 404。

## 9. 设计取舍

1. 重试不创建新退款，保证幂等键唯一与对账一致。
2. 重试逻辑独立成服务，避免 PaymentService 自调用绕过事务代理。
3. 视图暴露 `lastError`，但不暴露渠道响应体。
4. 重试仍走原有行锁与累计金额校验。

## 10. 已知限制

1. 没有自动重试与重试次数限制。
2. 没有管理端重试按钮。
3. 渠道失败码未结构化保存。
4. 重试不区分瞬时故障与永久失败。

## 11. 对应提交

    feat: 支持失败退款重试
    7aacd64

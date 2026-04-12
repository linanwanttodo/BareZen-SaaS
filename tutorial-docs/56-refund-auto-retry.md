# 第 56 步：失败退款自动重试

本步在手动重试之上增加自动重试调度：失败退款按退避时间自动重新调用渠道，
最多 5 次，超过后保留 FAILED 记录等待人工处理。

## 1. 本步目标

1. 退款表新增 `retry_count` 与 `next_retry_at`。
2. 首次失败 1 分钟后重试，之后 5、15、30、60 分钟。
3. 共 5 次自动重试，超过后不再自动调度。
4. 后台每 60 秒扫描到期失败退款，单批最多 20 条。
5. 重试成功清零次数与下次时间，并发布成功事件。
6. 重试失败更新失败原因并安排下一次。
7. 手动重试接口仍然可用，不受自动调度状态限制。

## 2. 非目标

1. 不实现指数退避配置化。
2. 不实现按渠道区分重试策略。
3. 不实现死信与人工工单联动。
4. 不实现管理端重试看板。

## 3. 重试策略

| 已失败次数 | 下次重试 |
|---|---|
| 1 | 1 分钟后 |
| 2 | 5 分钟后 |
| 3 | 15 分钟后 |
| 4 | 30 分钟后 |
| 5 | 60 分钟后 |
| 6 及以上 | 不再自动重试 |

参数在 `RefundRetryPolicy` 中集中定义，便于后续调整。

## 4. 数据变化

    ALTER TABLE refunds
        ADD COLUMN retry_count int NOT NULL DEFAULT 0,
        ADD COLUMN next_retry_at timestamptz;

    CREATE INDEX idx_refunds_retry_due
        ON refunds (next_retry_at)
        WHERE status = 'FAILED';

## 5. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/resources/db/migration/V5__refund_retry.sql
    ├── src/main/java/.../refund/RefundEntity.java
    ├── src/main/java/.../refund/RefundRepository.java
    ├── src/main/java/.../refund/RefundRetryPolicy.java
    ├── src/main/java/.../service/RefundFailureRecorder.java
    ├── src/main/java/.../service/RefundRetryService.java
    ├── src/main/java/.../service/RefundRetryScheduler.java
    ├── src/main/java/.../service/PaymentService.java
    ├── src/test/java/.../refund/RefundRetryPolicyTest.java
    └── src/test/java/.../service/RefundFailureRecorderTest.java

## 6. 处理流程

1. 退款失败，独立事务写入 FAILED 记录。
2. 记录递增 `retry_count`，按策略计算 `next_retry_at`。
3. 调度器每 60 秒查询到期记录。
4. 逐条调用与手动重试相同的服务方法。
5. 成功：状态 SUCCEEDED，清零次数与时间，发布成功事件。
6. 失败：独立事务更新失败原因与新时间，发布失败事件。
7. 次数超过 5 次后 `next_retry_at` 为空，不再自动处理。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service -am test

## 8. 预期输出

支付模块 36 个测试通过，全量 `./mvnw verify` 为 BUILD SUCCESS。

新增测试：

- `RefundRetryPolicyTest` 3 个：首次 1 分钟、第五次 60 分钟、超过上限为空。
- `RefundFailureRecorderTest` 断言重试次数与下次时间。

## 9. 手工验证

1. 制造一次渠道退款失败。
2. 查询退款表：`status=FAILED`、`retry_count=1`、`next_retry_at` 约 1 分钟后。
3. 修复渠道配置。
4. 等待一个调度周期，退款变为 SUCCEEDED，`retry_count=0`、`next_retry_at` 为空。
5. 若持续失败，确认 `retry_count` 递增且间隔逐步拉长。
6. 第 6 次失败后 `next_retry_at` 为空，调度不再选中。

## 10. 设计取舍

1. 退避与上限集中在一个策略类，避免散落魔法数字。
2. 调度批量上限 20 条，避免单轮占用过久。
3. 自动重试复用手动重试逻辑，保证幂等与累计金额校验一致。
4. 失败记录使用独立事务，主事务回滚不影响重试元数据。
5. 手动重试仍可对已耗尽自动次数的退款执行，便于运营兜底。

## 11. 已知限制

1. 未实现多实例抢占，多个实例可能同时扫描同一批退款。
2. 未实现按渠道失败类型决定是否重试。
3. 未实现重试次数与间隔的配置化。
4. 未实现运营看板与告警。

## 12. 对应提交

    feat: 自动重试失败退款
    1a78df2

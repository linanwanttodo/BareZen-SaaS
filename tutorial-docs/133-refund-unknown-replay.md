# 第 133 步：结果未知的退款不再重放渠道请求

上线审计 P1（资金与账单第 3 条）：同幂等键重放退款时，UNKNOWN 状态会被
重置为 PENDING 并再次调用渠道；渠道幂等不足时会重复退款。

## 1. 修复

1. `RefundStateService.reserve`：已存在 UNKNOWN 退款时原样返回，
   不改状态、不刷新重试时间。
2. `PaymentService.createRefund`：收到 UNKNOWN 直接返回现有视图，
   不调用渠道；记录告警，等待对账或人工核对。
3. FAILED 仍允许按幂等键重试（有退避与余额复核），PENDING 仍走对账任务。

## 2. 验证

    ./mvnw -o -B -pl backend/services/barezen-payment-service test

payment 99 个测试，0 失败。新增用例：UNKNOWN 重放保持 UNKNOWN，
且不写库（`saveAndFlush` 零调用）。

## 3. 文件

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/RefundStateService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentService.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/service/RefundStateServiceTest.java

## 4. 对应提交

- fix: 结果未知的退款不再重放渠道请求
- docs: 补充退款未知状态教程

# 第 132 步：过期回收前主动向渠道对账

上线审计 P1（资金与账单第 1 条）：支付回调丢失时，过期任务直接把
`REQUIRES_CONFIRMATION` 意图取消，渠道已扣款但本地无订阅、无账单、无权益。

## 1. 取消前对账

`PaymentService.expireDueIntents` 处理每条到期意图时：

1. 先调用渠道 `queryPaid`；
2. 渠道确认已支付：条件更新 `REQUIRES_CONFIRMATION → SUCCEEDED`
   （`transitionStatus`，只影响仍待确认的行），发布支付成功事件，
   不再取消；
3. 渠道明确未支付：按原逻辑条件取消；
4. 渠道不可达：记录告警并按未支付取消；渠道回调仍能把 CANCELED
   恢复为 SUCCEEDED（已有用例覆盖）。

并发安全：成功与取消都使用条件更新，回调同时到达时以先落库的状态为准，
不会双写事件（只有成功迁移的那一方发布事件）。

## 2. 文件

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/intent/PaymentIntentRepository.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/service/PaymentExpiryReconciliationTest.java

## 3. 验证

    ./mvnw -o -B -pl backend/services/barezen-payment-service test

结果：98 个测试，0 失败。新增用例：

1. 渠道已支付：发布成功事件，取消调用零次；
2. 渠道未支付：正常取消，不发布成功事件；
3. 渠道查询异常：回退取消（回调仍可恢复）。

## 4. 对应提交

- fix: 过期回收前先向渠道对账
- docs: 补充过期回收对账教程

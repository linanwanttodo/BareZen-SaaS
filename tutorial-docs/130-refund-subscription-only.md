# 第 130 步：退款缺少订阅归属时不再全量撤销

上线审计 P1（资金与账单第 2 条）：支付意图未关联订阅时，全额退款事件会让
权益服务按客户撤销**全部**有效权益，账单服务还会按「客户 + 金额」猜测冲正，
一个订阅的退款可能牵连其他订阅与手工授权。

## 1. 权益撤销只按订阅

`RefundSucceededListener`：

1. 只读取事件里的 `subscriptionId` 撤销对应订阅的权益；
2. 缺少订阅归属时记录告警并跳过，不再调用按客户的
   `revokeActiveEntitlements(customerId)`；
3. 事件仍正常 ack，后续由人工或对账流程补齐归属。

## 2. 账单冲正不猜

`RefundInvoiceService`：

1. 缺少 `subscriptionId` 时记录告警并返回 false，不再按「客户 + 金额」
   匹配已付款账单；
2. 删除 `findFirstByCustomerIdAndTotalAndStatusOrderByCreatedAtDesc`
   这个不再使用的仓储方法；
3. 冲正仍按订阅 + 全额 + PAID 状态精确匹配，退款单号幂等保持不变。

## 3. 文件

    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/messaging/RefundSucceededListener.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/messaging/RefundSucceededListenerTest.java

    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/service/RefundInvoiceService.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/invoice/InvoiceRepository.java
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/RefundInvoiceServiceTest.java

## 4. 验证

    ./mvnw -o -B -pl backend/services/barezen-billing-service,backend/services/barezen-entitlement-service test

结果：billing 52、entitlement 56，共 0 失败，BUILD SUCCESS。

新增用例：

1. 有订阅归属的退款只撤销该订阅权益，并断言从不按客户撤销；
2. 缺少订阅归属时撤销服务零交互（不再全量撤销）；
3. 缺少订阅归属的账单冲正返回 false 且不保存任何账单；
4. 账单冲正只按订阅匹配，不再查客户维度。

## 5. 对应提交

- fix: 退款只按订阅撤销权益与冲正账单
- docs: 补充退款归属严格化教程

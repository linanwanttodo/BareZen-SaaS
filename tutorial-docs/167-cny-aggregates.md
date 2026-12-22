# 第 167 步：仪表盘金额聚合限定 CNY

上线审计 P2：已收金额与日趋势把不同币种的最小单位直接相加，多币种租户会
得到无意义数字。

## 1. 修复

1. 账单统计 `paidTotal` 只统计 `currency = 'CNY'` 的已付金额；
2. 账单日趋势的开票/已收金额只统计 CNY 账单；
3. 支付日趋势的成功金额只统计 CNY 意图；
4. 仪表盘已收金额仍标注（CNY），语义与实现一致。

多币种租户后续可再按币种拆分展示；本期上线以 CNY 为结算币种。

## 2. 验证

billing 与 payment 模块测试全绿（现有用例均为 CNY 数据，结果不变）。

## 3. 文件

    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/invoice/InvoiceRepository.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/service/BillingService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/intent/PaymentIntentRepository.java

## 4. 对应提交

- fix: 仪表盘金额聚合限定 CNY

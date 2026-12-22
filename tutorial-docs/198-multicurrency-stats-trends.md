# 第 198 步：统计与趋势按币种拆分

审计 A-043：平台总览的已收金额、账单趋势和支付趋势此前写死只统计 CNY，
租户产生 USD 等币种数据时会被静默丢弃或混入同一序列。

## 1. 改动

账单侧：

- `InvoiceRepository.dailyTotals` 按日期与币种分组，去掉 `currency = 'CNY'` 过滤；
  `InvoiceTrendPoint` 增加 `currency` 字段。
- 删除只汇总 CNY 的 `sumAmountPaidByTenantIdExcludingStatusAndCurrency`，改为
  `sumAmountPaidByCurrency` 返回币种与金额。
- 新增 `TenantBillingStats(invoices, paidInvoices, paidByCurrency)`，租户账单统计接口
  改为按币种返回已收金额。
- `BillingService.trends` 按币种分组，空租户仍回退为 CNY 全零序列。

支付侧：

- `PaymentIntentRepository.dailyTotals` 按日期与币种分组并去掉 CNY 过滤；
  `PaymentTrendPoint` 增加 `currency` 字段。
- `PaymentService.trends` 按币种分组，空租户仍回退为 CNY 全零序列。

前端：

- `InvoiceTrendPoint`、`PaymentTrendPoint` 增加 `currency`；`PlatformStats` 用
  `paidByCurrency` 替换 `paidTotal`。
- 总览页「已收金额」逐币种格式化并以斜杠拼接；账单趋势与支付趋势按币种分别渲染
  图表并使用对应币种格式化金额、标注标题币种。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/platform/barezen-common-web install -DskipTests
    ./mvnw -o -B -pl backend/services/barezen-billing-service test
    ./mvnw -o -B -pl backend/services/barezen-payment-service test

结果：账单 58 个单元测试、支付 115 个单元测试全部通过。新增
`separatesCurrenciesInTrendsAndStats` 与 `separatesCurrenciesInTrends` 覆盖 CNY、USD
同日数据的趋势拆分与已收金额分币种汇总。

前端：

    export PATH=/home/lin/.nvm/versions/node/v24.15.0/bin:$PATH
    pnpm lint
    pnpm -r typecheck
    pnpm -r test
    pnpm build

结果：ESLint、类型检查、单元测试与构建全部通过。

## 3. 接口变化

- `GET /admin-api/v1/billing/tenants/{tenantId}/stats` 的响应由
  `{invoices, paidInvoices, paidTotal}` 改为
  `{invoices, paidInvoices, paidByCurrency}`。
- 账单趋势与支付趋势每个数据点新增 `currency`，同一币种内按日期升序。

## 4. 文件

    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/invoice/InvoiceRepository.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/service/BillingService.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/InternalBillingController.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/InvoiceTrendPoint.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/TenantBillingStats.java
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/service/BillingTrendServiceTest.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/intent/PaymentIntentRepository.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/PaymentTrendPoint.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/service/PaymentTrendServiceTest.java
    frontend/packages/api-client/src/index.ts
    frontend/packages/shared-types/src/index.ts
    frontend/apps/admin-console/src/pages/DashboardPage.vue

## 5. 对应提交

- feat: 统计与趋势按币种拆分

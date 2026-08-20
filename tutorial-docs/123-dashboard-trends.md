# 第 123 步：仪表盘近 14 天趋势

上线体检记录：仪表盘只有累计数字，看不出最近业务走向；「已收金额」统计
只累计状态为 PAID 的账单总额，部分付款的账单收到的钱不显示，与趋势口径
也不一致。本步补上按天的账单与支付趋势，并统一实收口径。

## 1. 后端趋势接口

账单服务与支付服务各新增一个按天聚合接口：

    GET /internal-api/v1/billing/tenants/{tenantId}/trends?days=14
    GET /internal-api/v1/payments/tenants/{tenantId}/trends?days=14

1. 聚合在数据库完成：按 `cast(created_at as date)` 分组，窗口按服务器时区
   从今天往前推 N 天；N 夹在 1 到 90，默认 14。
2. 账单趋势返回每日账单数、开票金额（作废账单不计入）与已收金额；
   支付趋势返回每日意图数、成功数与成功金额（只统计 SUCCEEDED）。
3. 服务层把查询结果补零成完整序列，页面不需要处理缺日期。
4. 两个接口分别复用 `BILLING.READ`、`PAYMENT.READ` 权限点，
   网关按既有 `/admin-api` 路径映射转发，无新增路由。
5. `day` 是 H2 保留字，列别名使用 `summary_day`。

## 2. 实收口径统一

「已收金额」从「PAID 账单的 total 之和」改为「非作废账单的 amount_paid 之和」：

1. 部分付款的账单计入实收，与趋势图的已收金额一致。
2. 作废账单仍不计入。
3. 原 `sumTotalByTenantIdAndStatus` 无调用方，一并删除。

## 3. 前端图表

新增两个无依赖的 SVG 组件，不引入图表库：

1. `TrendBars`：分组柱状图，展示开票金额（浅色）与已收金额（深色），
   高度按当日最大值归一，柱体带 `title` 提示。
2. `TrendLine`：单折线图，展示支付成功金额，点带 `title` 提示。
3. 视图框高度包含顶部留白与日期轴，修复日期标签被裁剪的问题。
4. 序列全为零时显示说明文案，不渲染空白坐标轴。
5. 仪表盘新增「指标租户」下拉框，切换后指标与趋势一起刷新；
   趋势与服务状态分开容错，趋势接口失败只影响对应卡片。

## 4. 文件

    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/invoice/InvoiceRepository.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/service/BillingService.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/InternalBillingController.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/InvoiceTrendPoint.java
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/service/BillingTrendServiceTest.java

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/intent/PaymentIntentRepository.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/InternalPaymentController.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/PaymentTrendPoint.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/service/PaymentTrendServiceTest.java

    frontend/packages/shared-types/src/index.ts
    frontend/packages/api-client/src/index.ts
    frontend/apps/admin-console/src/components/TrendBars.vue
    frontend/apps/admin-console/src/components/TrendLine.vue
    frontend/apps/admin-console/src/pages/DashboardPage.vue

    docs/API.md

## 5. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-billing-service,backend/services/barezen-payment-service test

结果：

    billing   52 个测试，0 失败（新增 4 个趋势用例，含 H2 上的原生聚合查询）
    payment   94 个测试，0 失败（新增 3 个趋势用例）
    BUILD SUCCESS

前端：

    pnpm --filter @barezen/admin-console typecheck
    pnpm --filter @barezen/admin-console test
    pnpm --filter @barezen/admin-console build

结果：类型检查通过，4 个测试通过，构建成功。

本地容器验证（dev，认证关闭）：

1. 为首个租户创建 3 张账单（开票 4200 分、实收 1200 分）并确认 2 笔
   manual 支付（成功 3600 分）。
2. `GET /admin-api/v1/billing/tenants/{id}/trends?days=14`：14 个点，
   当日 `invoiceCount=3, invoicedTotal=4200, paidTotal=1200`。
3. `GET /admin-api/v1/payments/tenants/{id}/trends?days=14`：当日
   `intentCount=2, succeededCount=2, succeededTotal=3600`。
4. 仪表盘选择该租户：柱状图与折线图渲染当日柱体与折点，
   x 轴日期标签完整；`已收金额` 卡片显示 12.00，与趋势口径一致。
5. 截图核对「系统服务」页消息队列区块与仪表盘趋势区块。

## 6. 对应提交

1. `feat: 仪表盘增加近 14 天业务趋势`
2. `docs: 补充仪表盘趋势教程`

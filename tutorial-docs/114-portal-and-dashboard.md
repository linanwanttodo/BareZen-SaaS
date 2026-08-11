# 第 114 步：开发者门户注册页与业务页面

第 113 步之后，后端注册与租户隔离都已就绪，但开发者门户只有工作区与文档两页，
注册和邮箱验证没有界面，租户也无法查看自己的客户、订阅与用量。本步补齐门户
入口与业务页面，管理台仪表盘增加业务指标。

## 1. 注册与邮箱验证页

1. 新增 `/register` 注册页：邮箱、显示名称、密码，提交后显示「如果邮箱可用，
   验证邮件已发送」，不直接登录。
2. 新增 `/verify-email` 验证页：从查询串读取 `token` 调用验证接口，
   成功提示去登录，失败提示链接无效。
3. 登录页增加「没有账号？注册」入口；门户外壳把注册页与验证页按独立布局渲染。
4. `api-client` 增加 `register` 与 `verifyEmail`。

## 2. 工作区密钥管理

1. 应用列表增加 API Key 前缀列与「轮换密钥」操作。
2. 轮换后只在页面展示一次新 Key 与新 Secret，随后刷新列表。
3. `shared-types` 的 `ApplicationView` 增加 `apiSecret`。

## 3. 客户与订阅页

新增 `/resources` 页面：

1. 按当前租户加载客户列表，选择客户后加载订阅。
2. 展示订阅状态、当前周期与周期末取消标记。
3. 展示最近 30 天首个计量项的用量合计与事件数。
4. 全部数据来自真实接口，空数据与错误状态完整。

## 4. 仪表盘业务指标

1. 租户服务增加 `GET /internal-api/v1/tenants/stats`：租户总数与启用数。
2. 订阅服务增加 `GET /internal-api/v1/subscriptions/tenants/{id}/stats`：
   客户数、活跃客户数、订阅数、活跃订阅数。
3. 账单服务增加 `GET /internal-api/v1/billing/tenants/{id}/stats`：
   账单数、已支付账单数、已支付金额合计。
4. 支付服务增加 `GET /internal-api/v1/payments/tenants/{id}/stats`：
   支付意图数与成功数。
5. 管理台仪表盘增加业务指标区，任一服务不可用时对应指标显示「—」，
   不影响其余指标与页面渲染。

## 5. 文件

    frontend/packages/api-client/src/index.ts
    frontend/packages/shared-types/src/index.ts

    frontend/apps/developer-portal/src/main.ts
    frontend/apps/developer-portal/src/App.vue
    frontend/apps/developer-portal/src/pages/LoginPage.vue
    frontend/apps/developer-portal/src/pages/RegisterPage.vue
    frontend/apps/developer-portal/src/pages/VerifyEmailPage.vue
    frontend/apps/developer-portal/src/pages/WorkspacePage.vue
    frontend/apps/developer-portal/src/pages/ResourcesPage.vue

    frontend/apps/admin-console/src/pages/DashboardPage.vue

    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantRepository.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantService.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/web/InternalTenantController.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/customer/CustomerRepository.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/subscription/SubscriptionRepository.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionService.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/InternalSubscriptionController.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/invoice/InvoiceRepository.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/service/BillingService.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/InternalBillingController.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/intent/PaymentIntentRepository.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/InternalPaymentController.java

    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/TenantApiTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionApiTest.java

## 6. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/services/barezen-tenant-service test
    ./mvnw -o -pl backend/services/barezen-subscription-service test
    ./mvnw -o -pl backend/services/barezen-billing-service,backend/services/barezen-payment-service test
    cd frontend && pnpm -r typecheck && pnpm -r test
    pnpm --filter @barezen/developer-portal build

结果：

    tenant        34 个测试，0 失败（新增统计用例）
    subscription  73 个测试，0 失败（新增租户统计用例）
    billing       48 个测试，0 失败
    payment       91 个测试，0 失败
    前端 typecheck 与 37 个单元测试通过，门户构建成功

## 7. 已知限制

1. 仪表盘业务指标按当前选中租户展示；平台级跨租户汇总需要额外的聚合接口。
2. 客户与订阅页只读，创建客户、发起结账仍需第三方通过开放 API 或管理台操作。
3. 门户未做租户级权限区分，登录用户能看到所属租户的应用与资源。

## 对应提交

| 提交 | 说明 |
|---|---|
| 551016c | feat: 开发者门户注册与验证页 |
| 31b71c4 | feat: 门户工作区展示密钥前缀并支持轮换 |
| 63d564a | feat: 门户增加客户订阅与用量页 |
| 8d325ac | feat: 仪表盘增加业务指标 |
| （本教程提交） | docs: 补充门户与仪表盘教程 |
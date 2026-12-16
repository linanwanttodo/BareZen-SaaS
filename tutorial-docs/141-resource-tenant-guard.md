# 第 141 步：按资源归属校验租户

上线审计 P0-4 绕过路径之三：按资源 ID 查询的接口（账单、支付意图）在加载
资源后没有比对资源所属租户，非管理员拿到 ID 即可跨租户读取。

## 1. 修复

新增 `ResourceTenantGuard`（common-web）：

1. 读取当前请求的调用者头与角色；
2. 管理员或没有调用者头的内部调用放行；
3. 其他调用者按资源 `tenantId` 校验成员关系，非成员返回 404。

启用条件与租户拦截器一致（`barezen.tenant-scope.enforcement-enabled=true`）。

接入点：

- `GET /internal-api/v1/billing/invoices/{id}`：加载账单后校验；
- `GET /internal-api/v1/payments/intents/{id}`：加载支付意图后校验。

## 2. 验证

common-web 测试全绿（新增 5 个守卫用例：非成员 404、成员放行、管理员放行、
无调用者头放行、无请求上下文放行）。billing 与 payment 模块测试同时通过。

## 3. 已知剩余

客户、订阅、用量事件的按 ID 接口仍需接入同一守卫；JSON 体租户解析
（entitlements grant）改为查询参数或资源反查属后续步骤。

## 4. 文件

    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/ResourceTenantGuard.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantScopeAutoConfiguration.java
    backend/platform/barezen-common-web/src/test/java/com/barezen/saas/common/web/security/ResourceTenantGuardTest.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/InternalBillingController.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/InternalPaymentController.java

## 5. 对应提交

- fix: 账单与支付按资源归属校验租户
- docs: 补充资源归属校验教程

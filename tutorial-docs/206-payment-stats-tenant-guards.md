# 第 206 步：支付统计与趋势补显式租户校验

支付服务的租户统计与趋势接口路径包含 `/tenants/{tenantId}`，但控制器内尚未
显式调用 `ResourceTenantGuard`。与其余服务保持一致，补充显式校验并覆盖测试。

## 1. 改动

- `InternalPaymentController.tenantStats` 与 `tenantTrends` 解析租户 ID 后调用
  `requireTenantAccess`，非成员返回 404。
- `PaymentTenantIsolationTest` 增加非成员访问统计/趋势返回 404、成员返回 200 的用例。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-payment-service test

结果：117 个测试全部通过，`PaymentTenantIsolationTest` 共 9 个用例。

## 3. 文件

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/InternalPaymentController.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentTenantIsolationTest.java

## 4. 对应提交

- fix: 支付统计与趋势补显式租户校验

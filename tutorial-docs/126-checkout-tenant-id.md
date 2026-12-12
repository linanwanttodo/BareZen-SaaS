# 第 126 步：托管结账支付补齐租户参数

上线审计（2026-12-11）P0-1：托管结账支付 100% 失败。支付服务的幂等键查询
早已改为「租户内唯一」，要求同时传 `tenantId`，但订阅服务的客户端仍只传
`idempotencyKey`，支付服务直接返回 400，`pay` 与过期会话对账全部失败。

## 1. 客户端契约

1. `PaymentClient.findByIdempotencyKey` 增加 `UUID tenantId` 参数，
   与支付服务 `GET /internal-api/v1/payments/intents?tenantId=&idempotencyKey=`
   保持一致。
2. `RestPaymentClient` 请求同时携带 `tenantId` 与 `idempotencyKey`；
   其他方法（`findById`、`linkSubscription`、`createIntent`、`confirmIntent`、
   `initiateIntent`、`syncIntent`）逐一核对，无其他契约漂移。
3. `CheckoutService` 三个调用点统一使用结账会话的租户：
   首次支付、并发确认后的重读、过期会话对账。

## 2. 测试加固

1. `CheckoutApiTest` 的支付桩改为严格匹配真实契约：
   - 缺少 `tenantId` 直接返回 400，模拟真实支付服务；
   - 查询到的意图租户与请求租户不一致按不存在处理；
   - 记录最近一次查询的租户，`payCreatesActiveSubscriptionAndReturnsSuccessUrl`
     断言其等于会话租户。缺少参数的实现会让用例失败。
2. Mockito 用例的桩改为两参数匹配（`any(), anyString()`），
   对账首用例显式断言 `eq(session.tenantId())`。

## 3. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/PaymentClient.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/RestPaymentClient.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/CheckoutService.java

    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/CheckoutApiTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/service/CheckoutReconciliationTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/service/CheckoutChannelTest.java

## 4. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-subscription-service test

结果：

    订阅服务 73 个测试，0 失败（含严格支付桩与租户断言）
    BUILD SUCCESS

容器验证（本地完整栈，manual 渠道）：

1. 管理端创建租户、产品、月付套餐、价格（9900 分）、客户与结账会话。
2. `POST /platform-api/v1/checkout/sessions/{id}/pay`
   body `{"provider":"manual","providerReference":"..."}`。
3. 返回 200：`subscriptionId` 非空、`status=ACTIVE`。
4. 数秒后查询账单：`PAID`、金额 9900 分，由订阅创建事件自动生成。
5. 权益为空符合预期：该产品未绑定功能，事件链本身已跑通。

修复前同一调用返回 400「支付请求不合法」；修复后整条
「结账会话 → 支付 → 订阅 → PAID 账单」链路可用。

## 5. 对应提交

- fix: 托管结账按租户查询支付幂等键
- docs: 补充托管结账租户参数教程

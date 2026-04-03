# 第 48 步：Stripe 支付渠道

本步在支付服务中加入多渠道框架，并实现第一个真实外部渠道 Stripe Checkout：
支付意图可以指定渠道，发起后返回 Stripe 托管支付页地址，查询后确认支付结果。

## 1. 本步目标

1. 创建支付意图时可选 `provider`，默认 `manual`，当前支持 `stripe`。
2. 新增 `POST /internal-api/v1/payments/intents/{id}/initiate`，创建 Stripe Checkout Session。
3. 新增 `POST /internal-api/v1/payments/intents/{id}/sync`，查询 Stripe 支付状态，已支付则确认并发布事件。
4. 支付意图保存渠道引用与客户端跳转地址。
5. 渠道密钥缺失时返回 503，不静默降级为手工支付。
6. 使用本地 HTTP 桩验证请求参数与响应解析，不依赖真实 Stripe 账号。

## 2. 非目标

1. 不实现 Stripe Webhook，当前通过同步查询确认结果。
2. 不实现 Stripe 退款。
3. 不实现支付宝、微信支付（见第 49 步）。
4. 不把 Stripe 接入托管结账页面（见第 49 步）。

## 3. 前置条件

1. 已完成第 47 步。
2. 已执行支付库 V3 迁移。
3. 需要 Stripe 测试密钥才能连接真实环境。

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/resources/db/migration/V3__payment_channel_payload.sql
    ├── src/main/java/.../provider/PaymentProvider.java       渠道扩展
    ├── src/main/java/.../provider/ProviderCheckout.java
    ├── src/main/java/.../provider/PaymentInitiation.java
    ├── src/main/java/.../provider/StripeProvider.java
    ├── src/main/java/.../intent/PaymentIntentEntity.java     client_payload
    ├── src/main/java/.../service/PaymentService.java         initiate/sync
    ├── src/main/java/.../web/InitiatePaymentRequest.java
    ├── src/main/java/.../web/PaymentIntentView.java
    ├── src/main/java/.../web/CreatePaymentIntentRequest.java
    └── src/test/java/.../provider/StripeProviderTest.java

## 5. 配置

    barezen:
      payments:
        stripe:
          secret-key: ${BAREZEN_STRIPE_SECRET_KEY:}
          api-base: ${BAREZEN_STRIPE_API_BASE:https://api.stripe.com}

未配置密钥时，发起 Stripe 支付返回 `COMMON_SERVICE_UNAVAILABLE`。

## 6. 接口

创建支付意图：

    POST /internal-api/v1/payments/intents
    {
      "tenantId": "...",
      "customerId": "...",
      "amount": 9900,
      "currency": "CNY",
      "description": "专业版月付",
      "idempotencyKey": "order-001",
      "provider": "stripe"
    }

发起渠道支付：

    POST /internal-api/v1/payments/intents/{id}/initiate
    {"successUrl":"https://app.example.com/success","cancelUrl":"https://app.example.com/cancel"}

响应新增 `clientPayload`，内容为 Stripe 托管支付页地址。

查询支付结果：

    POST /internal-api/v1/payments/intents/{id}/sync

已支付时状态变为 `SUCCEEDED`，同时发布 `payment.intent.succeeded`。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service -am test

## 8. 预期输出

支付模块 24 个测试通过，其中 `StripeProviderTest` 3 个，覆盖创建会话、查询已支付与未配置密钥。

## 9. 设计取舍

1. 渠道只需实现 `createCheckout` 与 `queryPaid`，手工渠道保持原有同步确认。
2. Stripe 使用 Checkout Session，客户端只拿到跳转地址，不接触密钥与支付意图。
3. 金额与币种来自支付意图，渠道不重新计算。
4. 同步查询作为第一阶段确认方式，Webhook 后续补充以提升可靠性。

## 10. 已知限制

1. 未接入 Stripe Webhook，页面关闭后需要主动查询。
2. Stripe 退款未实现。
3. 支付意图只支持 CNY 等 Stripe 支持的币种，币种兼容性由 Stripe 返回错误。
4. 支付宝与微信支付见第 49 步。
5. 托管结账页的渠道选择见第 49 步。

## 对应提交

    feat: 增加 Stripe 支付渠道
    b841945

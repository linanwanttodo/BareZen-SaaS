# 第 49 步：支付宝、微信支付与结账渠道接入

本步完成多渠道支付的剩余部分：支付宝电脑网站支付、微信支付 v3 Native 下单，
并把 manual、Stripe、支付宝、微信支付四种渠道接入托管结账页。

## 1. 本步目标

1. 支付宝：本地生成 RSA2 签名的电脑网站支付跳转地址，查询接口判断交易状态。
2. 微信支付：调用 v3 Native 下单接口，返回二维码内容，查询订单状态。
3. 支付意图支持 `manual`、`stripe`、`alipay`、`wechat` 四种渠道。
4. 托管结账页面新增渠道选择；跳转支付返回 PENDING 与跳转地址。
5. 微信支付在页面内轮询查询，支付成功后自动完成订阅。
6. 支付宝与 Stripe 支付完成后回到结账页，调用同步接口完成订阅。
7. 已发起渠道支付但会话过期时，仍允许同步结果并完成订阅。
8. 使用本地 HTTP 桩与临时 RSA 密钥验证协议，不依赖真实商户账号。

## 2. 非目标

1. 不接入支付宝、微信的异步通知回调，当前使用主动查询。
2. 不实现支付宝、微信退款。
3. 不实现 Stripe Webhook。
4. 不实现微信 JSAPI、小程序支付与支付宝手机网站支付。

## 3. 渠道对照

| 渠道 | 发起方式 | 客户端展示 | 结果确认 |
|---|---|---|---|
| manual | 同步确认 | 无 | confirm 接口 |
| stripe | Checkout Session | 托管支付页 URL | 同步查询 Session |
| alipay | 签名的 page.pay URL | 支付宝收银台 URL | alipay.trade.query |
| wechat | v3 Native 下单 | 二维码内容 code_url | 查询订单 trade_state |

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/java/.../provider/RsaSignatures.java
    ├── src/main/java/.../provider/AlipayProvider.java
    ├── src/main/java/.../provider/WechatProvider.java
    ├── src/main/java/.../service/PaymentService.java        允许四种渠道
    └── src/test/java/.../provider/ChannelProviderTest.java

    backend/services/barezen-subscription-service/
    ├── src/main/java/.../client/PaymentClient.java           initiate/sync
    ├── src/main/java/.../client/RestPaymentClient.java
    ├── src/main/java/.../client/PaymentIntent.java          clientPayload
    ├── src/main/java/.../service/CheckoutService.java       渠道编排
    ├── src/main/java/.../web/PayCheckoutRequest.java        provider/returnUrl
    ├── src/main/java/.../web/PayCheckoutResponse.java
    └── src/test/java/.../service/CheckoutChannelTest.java

    frontend/
    ├── packages/shared-types/src/index.ts                   CheckoutPayResponse
    ├── packages/api-client/src/index.ts                     payCheckoutSession
    └── apps/hosted-checkout/src/pages/CheckoutPage.vue      渠道选择与轮询

## 5. 支付宝实现要点

### 5.1 配置

    barezen:
      payments:
        alipay:
          app-id: ${BAREZEN_ALIPAY_APP_ID:}
          private-key: ${BAREZEN_ALIPAY_PRIVATE_KEY:}
          public-key: ${BAREZEN_ALIPAY_PUBLIC_KEY:}
          notify-url: ${BAREZEN_ALIPAY_NOTIFY_URL:}
          gateway: ${BAREZEN_ALIPAY_GATEWAY:https://openapi.alipay.com/gateway.do}

私钥为 PKCS8 Base64，公钥为 X509 Base64，均可带 PEM 头尾。

### 5.2 跳转地址

参数放入 `TreeMap` 保证字典序，签名内容为：

    app_id=...&biz_content=...&charset=utf-8&format=JSON&method=alipay.trade.page.pay&...

使用 `SHA256withRSA` 对签名内容签名，Base64 后作为 `sign` 参数。
`biz_content` 包含：

- `out_trade_no`：支付意图 ID。
- `product_code`：`FAST_INSTANT_TRADE_PAY`。
- `total_amount`：分转元的两位小数字符串。
- `subject`：支付描述。

### 5.3 查询

调用 `alipay.trade.query`，`trade_status` 为 `TRADE_SUCCESS` 或
`TRADE_FINISHED` 视为已支付。

## 6. 微信支付实现要点

### 6.1 配置

    barezen:
      payments:
        wechat:
          mch-id: ${BAREZEN_WECHAT_MCH_ID:}
          app-id: ${BAREZEN_WECHAT_APP_ID:}
          serial-no: ${BAREZEN_WECHAT_SERIAL_NO:}
          private-key: ${BAREZEN_WECHAT_PRIVATE_KEY:}
          notify-url: ${BAREZEN_WECHAT_NOTIFY_URL:}
          api-base: ${BAREZEN_WECHAT_API_BASE:https://api.mch.weixin.qq.com}

### 6.2 请求签名

`Authorization` 头格式：

    WECHATPAY2-SHA256-RSA2048 mchid="...",nonce_str="...",signature="...",timestamp="...",serial_no="..."

签名内容为五行：

    METHOD
    PATH
    TIMESTAMP
    NONCE
    BODY

使用商户私钥做 `SHA256withRSA`，Base64 后放入 `signature`。

### 6.3 下单与查询

- 下单：`POST /v3/pay/transactions/native`，返回 `code_url`。
- 查询：`GET /v3/pay/transactions/out-trade-no/{out_trade_no}?mchid=...`，
  `trade_state=SUCCESS` 视为已支付。

## 7. 结账编排

    POST /platform-api/v1/checkout/sessions/{id}/pay
    {
      "provider": "alipay",
      "returnUrl": "https://checkout.example.com/checkout/{id}",
      "providerReference": null
    }

### 7.1 首次请求

1. 按幂等键 `checkout-{sessionId}` 查询支付意图。
2. 不存在则按渠道创建。
3. 非 manual 渠道调用支付服务 `initiate`，保存渠道引用与客户端数据。
4. 返回 `PENDING`、渠道名与 `clientPayload`。

### 7.2 返回页面或轮询

- 支付宝、Stripe：前端直接跳转 `clientPayload`。
- 微信：页面展示二维码内容，每 3 秒再次调用 pay。
- 再次调用时已存在 `clientPayload`，服务改为调用 `sync`。
- `sync` 返回已支付后，结账服务完成订阅并返回 `ACTIVE`。

### 7.3 过期宽限

支付已发起但会话过期时，只要支付意图带有 `clientPayload`，
仍允许同步渠道结果并完成订阅；未发起支付的过期会话仍然返回 409。

## 8. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service,backend/services/barezen-subscription-service -am test

    cd frontend
    pnpm --filter @barezen/hosted-checkout build
    pnpm test:e2e

## 9. 预期输出

    Payment: 26 tests
    Subscription: 34 tests
    api-client: 11 tests
    Playwright: 8 passed

`ChannelProviderTest` 2 个用例验证支付宝签名 URL 与查询、微信签名头与 Native 下单、
扫码支付查询。`CheckoutChannelTest` 验证渠道发起返回 PENDING 与跳转地址。

## 10. 手工验证

1. 启动网关与支付、订阅服务。
2. 创建产品、套餐、价格、客户与结账会话。
3. 打开托管结账页，选择渠道。
4. 未配置商户参数时，选择支付宝或微信支付应返回明确错误，而不是假装成功。
5. 配置测试商户参数后，支付宝跳转收银台，微信展示二维码。
6. 支付完成后回到结账页，订阅状态变为 ACTIVE，账单为已付款，权益自动授予。

## 11. 安全与合规

1. 商户私钥只来自环境变量，不写入仓库、日志或响应。
2. 渠道查询失败统一返回 503，不泄露渠道响应体。
3. 支付意图只保存跳转地址或二维码内容，不保存密钥。
4. 前端不收集卡号与支付密码。
5. 生产必须使用 HTTPS 回调与返回地址。

## 12. 已知限制

1. 未接入异步通知，页面关闭后需要重新打开查询。
2. 支付宝与微信退款未实现。
3. 微信二维码只展示内容文本，未渲染图片。
4. 渠道币种与商户能力由渠道侧校验。
5. Stripe 仍只支持 Checkout Session，未实现退款与 Webhook。

## 13. 对应提交

    feat: 接入支付宝微信支付与结账渠道
    75000f5

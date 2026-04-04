# 第 50 步：支付渠道异步回调

本步为 Stripe、支付宝、微信支付增加异步通知入口：渠道完成支付后主动通知平台，
平台验签、解密、确认支付并发布 `payment.intent.succeeded`，不再只依赖页面主动查询。

## 1. 本步目标

1. 网关公开支付回调路径，不需要访问令牌。
2. 支付宝表单通知：RSA2 验签，`trade_status` 为成功时确认支付。
3. 微信支付 v3 通知：平台公钥验签，APIv3 密钥 AES-256-GCM 解密。
4. Stripe Webhook：HMAC-SHA256 验签，处理 `checkout.session.completed`。
5. 回调确认按支付意图状态幂等，重复通知不会重复发布事件。
6. 验签失败返回渠道要求的失败响应，不修改支付状态。

## 2. 非目标

1. 不实现回调重放窗口校验，当前只校验签名。
2. 不实现渠道证书自动下载与轮换。
3. 不实现退款回调。
4. 不实现回调日志表与人工重放。

## 3. 回调入口

| 渠道 | 路径 | Content-Type | 成功响应 |
|---|---|---|---|
| 支付宝 | `/platform-api/v1/payments/callbacks/alipay` | form | `success` |
| 微信支付 | `/platform-api/v1/payments/callbacks/wechat` | JSON | `{"code":"SUCCESS","message":"成功"}` |
| Stripe | `/platform-api/v1/payments/callbacks/stripe` | JSON | `ok` |

网关重写到支付服务 `/internal-api/v1/payments/callbacks/**`，不要求令牌。

## 4. 验签规则

### 4.1 支付宝

1. 剔除 `sign` 与 `sign_type`。
2. 其余非空参数按字典序拼接 `key=value&...`。
3. 使用支付宝公钥做 `SHA256withRSA` 验签。
4. `trade_status` 必须是 `TRADE_SUCCESS` 或 `TRADE_FINISHED`。
5. 取 `out_trade_no` 作为支付意图 ID。

### 4.2 微信支付

1. 使用平台公钥验证 `Wechatpay-Timestamp + "\n" + Wechatpay-Nonce + "\n" + body + "\n"`。
2. 取 `resource.ciphertext`、`resource.nonce`、`resource.associated_data`。
3. 使用 APIv3 密钥做 `AES/GCM/NoPadding` 解密，AAD 为 `associated_data`。
4. 解密后的 JSON 要求 `trade_state=SUCCESS`，取 `out_trade_no`。

### 4.3 Stripe

1. 解析 `Stripe-Signature` 中的 `t` 与 `v1`。
2. 计算 `HMAC-SHA256(webhookSecret, "t.payload")` 并比较。
3. 只处理 `checkout.session.completed`。
4. `data.object.payment_status` 必须为 `paid`，取 `data.object.id`。

## 5. 确认流程

1. 支付宝与微信按 `out_trade_no` 查支付意图；Stripe 按 `provider_reference` 查。
2. 锁定支付意图行。
3. 校验渠道与支付意图一致。
4. 已成功直接返回，保持幂等。
5. 仅待确认状态允许置为成功。
6. 发布 `payment.intent.succeeded`，Outbox 负责可靠投递。

## 6. 配置

    barezen:
      payments:
        alipay:
          public-key: ${BAREZEN_ALIPAY_PUBLIC_KEY:}
        wechat:
          api-v3-key: ${BAREZEN_WECHAT_API_V3_KEY:}
          platform-public-key: ${BAREZEN_WECHAT_PLATFORM_PUBLIC_KEY:}
        stripe:
          webhook-secret: ${BAREZEN_STRIPE_WEBHOOK_SECRET:}

未配置对应密钥时，回调验签必然失败并返回失败响应，不会误确认支付。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service,backend/gateway/barezen-gateway -am test

## 8. 预期输出

支付模块 29 个测试通过，网关 23 个测试通过。

其中协议测试覆盖：

- 支付宝签名通知验签。
- 微信支付通知验签与 AES-GCM 解密。
- Stripe Webhook 签名验证。
- 验签失败不返回支付意图标识。

## 9. 手工验证

1. 创建 Stripe 支付意图并记录 ID。
2. 使用测试 Webhook 密钥构造 `checkout.session.completed` 请求。
3. 调用回调地址，返回 `ok`。
4. 查询支付意图状态为 `SUCCEEDED`，Outbox 中出现支付成功事件。
5. 重复发送同一回调，返回成功且不会重复发布事件。

## 10. 安全要求

1. 回调地址只暴露网关，业务端口不发布。
2. 任何验签或解密失败都返回失败，不记录明文密钥与完整通知体。
3. 支付确认在数据库行锁内完成。
4. 生产必须使用 HTTPS，并在渠道后台配置回调地址。
5. 商户私钥、APIv3 密钥、Webhook 密钥只通过环境变量注入。

## 11. 已知限制

1. 未校验通知时间戳，存在重放可能，依赖渠道幂等与签名。
2. 未实现微信平台证书自动更新。
3. 回调未落库，排查依赖应用日志。
4. 支付宝与微信退款回调未实现。
5. Stripe 只处理 Checkout Session 完成事件。

## 12. 对应提交

    feat: 支持支付渠道异步回调
    7a48cef

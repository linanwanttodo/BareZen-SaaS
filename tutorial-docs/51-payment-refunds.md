# 第 51 步：支付渠道退款

本步把退款从手工渠道扩展到 Stripe、支付宝与微信支付：
创建退款时调用渠道退款接口，成功后才写入退款记录并更新支付意图状态。

## 1. 本步目标

1. Stripe 通过 Checkout Session 查询 `payment_intent`，再调用退款接口。
2. 支付宝调用 `alipay.trade.refund`，要求返回 `code=10000`。
3. 微信支付调用 v3 退款接口，接受 `SUCCESS` 或 `PROCESSING`。
4. 渠道失败时事务回滚，不产生成功的本地退款记录。
5. 退款累计上限、幂等键与金额校验沿用第 36 步的行锁逻辑。
6. 协议测试使用本地 HTTP 桩，不依赖真实商户。

## 2. 非目标

1. 不实现退款异步回调。
2. 不处理渠道退款失败后的自动重试。
3. 不实现部分退款的分摊到账单与权益。
4. 不实现退款审批流。

## 3. 渠道退款对照

| 渠道 | 接口 | 成功判定 |
|---|---|---|
| manual | 本地直接成功 | 固定成功 |
| Stripe | `POST /v1/refunds` | 返回 `id` |
| 支付宝 | `alipay.trade.refund` | `code=10000` |
| 微信支付 | `POST /v3/refund/domestic/refunds` | `status=SUCCESS` 或 `PROCESSING` |

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/java/.../provider/StripeProvider.java     refund
    ├── src/main/java/.../provider/AlipayProvider.java     refund
    ├── src/main/java/.../provider/WechatProvider.java     refund
    ├── src/test/java/.../provider/StripeProviderTest.java
    └── src/test/java/.../provider/ChannelProviderTest.java

## 5. 处理流程

1. 支付服务按支付意图加乐观锁与行锁，校验退款状态与累计金额。
2. 调用渠道退款接口。
3. 渠道成功后才插入退款记录并更新支付意图为 `REFUNDED` 或 `PARTIALLY_REFUNDED`。
4. 渠道异常抛出 503，事务回滚，调用方可重试。
5. 幂等键重复时返回已有退款，不重复调用渠道。

## 6. Stripe 退款细节

1. 使用 `provider_reference` 保存的 Checkout Session ID 查询 Session。
2. 读取 `payment_intent`，为空说明尚未支付，不允许退款。
3. 表单提交 `payment_intent` 与 `amount`。
4. 响应必须包含退款 `id`。

## 7. 支付宝退款细节

1. 参数使用 `alipay.trade.refund`。
2. `biz_content` 包含：
   - `out_trade_no`：支付意图 ID。
   - `refund_amount`：分转元的两位小数字符串。
   - `out_request_no`：退款 ID，保证渠道幂等。
3. 使用商户私钥 RSA2 签名。
4. `alipay_trade_refund_response.code` 必须为 `10000`。

## 8. 微信支付退款细节

1. 请求体包含 `out_trade_no`、`out_refund_no` 与 `amount`。
2. `amount` 包含退款金额、原订单金额与币种。
3. 使用商户私钥生成 `Authorization` 头。
4. `status` 为 `SUCCESS` 或 `PROCESSING` 视为已受理。

## 9. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service -am test

## 10. 预期输出

支付模块 31 个测试通过：

- `StripeProviderTest` 5 个，新增退款调用。
- `ChannelProviderTest` 5 个，新增支付宝与微信退款。

## 11. 手工验证

1. 使用 manual 渠道完成支付并创建退款，确认本地流程不变。
2. 配置测试商户后，使用 Stripe、支付宝、微信完成小额支付。
3. 创建退款，查询渠道后台确认退款单。
4. 重复提交同一幂等键，只返回已有退款，不重复扣款。

## 12. 安全与一致性

1. 退款金额来自请求，但受原支付金额与累计退款上限约束。
2. 渠道异常不落成功记录，避免本地显示已退款但渠道未退。
3. 渠道响应体不写入日志与响应。
4. 退款 ID 作为渠道幂等号。

## 13. 已知限制

1. 微信退款 `PROCESSING` 被当作成功写入本地，最终状态依赖后续对账。
2. 未实现退款回调，渠道异步失败不会自动回滚本地状态。
3. 部分退款不重新计算账单与权益。
4. 未实现退款审批与操作审计。

## 14. 对应提交

    feat: 实现支付渠道退款
    a472228

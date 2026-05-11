# 第 70 步：支付回调金额校验与手工渠道限制

本步修正三个支付安全问题：

1. 渠道回调只验签，不校验商户号与实付金额，存在用其他商户的小额支付伪造回调的风险。
2. 退款失败后重试会使用新的退款号，渠道侧可能重复退款。
3. 手工支付渠道在生产环境仍然可用，托管结账默认选中它，可以不付款开通订阅。

## 1. 问题一：回调只验签

原实现中，支付宝 `verifyNotify` 只做 RSA2 验签和交易状态判断，然后返回 `out_trade_no`。
微信 `parseNotify` 解密后只取 `out_trade_no`。Stripe `parseWebhook` 校验签名后只取 Session ID。

业务层 `confirmByCallback(provider, identifier)` 直接按引用找到支付意图并置为成功。
后续修正（b6f0472）把币种校验拆成两条规则：

1. 渠道报文实际携带币种（Stripe、微信）：币种不一致返回 409。
2. 渠道不携带币种（支付宝）：通知使用占位值 `*`，跳过币种比对，只比对金额。

同时手工渠道改为 fail-closed：`matchIfMissing=false`，只有 dev profile 的
`application-dev.yml` 显式设置 `barezen.payments.manual.enabled: true`。
任何环境漏配开关时手工渠道不可用，而不是意外可用。

攻击路径：

1. 攻击者用自己的支付宝商户应用创建一笔 0.01 元订单。
2. 把 `out_trade_no` 填成受害者的支付意图 UUID。
3. 支付后拿到支付宝签名的合法通知，原样转发到平台回调地址。
4. 平台验签通过，按 UUID 找到支付意图，未比对金额就置为成功。

## 2. 修正：回调携带金额与币种

新增统一通知对象：

    public record PaymentNotification(String reference, long amount, String currency) {
        // reference 非空、amount > 0、currency 统一大写
    }

各渠道解析后返回该对象：

### 2.1 支付宝

    if (!appId.equals(params.get("app_id"))) {
        log.warn("支付宝通知 app_id 不匹配");
        return Optional.empty();
    }
    ...
    amount = new BigDecimal(params.getOrDefault("total_amount", ""))
            .movePointRight(2).longValueExact();
    return Optional.of(new PaymentNotification(outTradeNo, amount, currency));

校验点：

1. 签名。
2. `app_id` 必须等于本平台配置的应用 ID。
3. `trade_status` 为 `TRADE_SUCCESS` 或 `TRADE_FINISHED`。
4. `total_amount` 能解析为最小货币单位，金额大于 0。
5. 币种不参与比较：支付宝异步通知不携带币种，通知使用占位值 `*`，
   业务层跳过币种比对，只比对金额。

### 2.2 微信支付

    if (!mchId.equals(payload.path("mchid").asString(""))
            || !appId.equals(payload.path("appid").asString(""))) {
        log.warn("微信支付通知商户号或应用号不匹配");
        return Optional.empty();
    }
    long amount = payload.path("amount").path("total").asLong(0);
    String currency = payload.path("amount").path("currency").asString("CNY");

校验点：平台公钥验签、AES-GCM 解密、`trade_state=SUCCESS`、商户号、应用号、金额与币种。

### 2.3 Stripe

    if (Math.abs(Instant.now().getEpochSecond() - signedAt) > 300) {
        log.warn("Stripe Webhook 时间戳超出容忍范围");
        return Optional.empty();
    }
    ...
    long amount = object.path("amount_total").asLong(0);
    String currency = object.path("currency").asString("");

校验点：HMAC 签名、时间戳 5 分钟内、事件类型、`payment_status=paid`、金额与币种。

Stripe 重试时会重新签名并刷新时间戳，5 分钟窗口不会拒绝正常重试。

## 3. 业务层比对金额

`PaymentService.confirmByCallback` 改为接收 `PaymentNotification`：

    if (!intent.getCurrency().equalsIgnoreCase(notification.currency())
            || intent.getAmount() != notification.amount()) {
        throw new BareZenException(CommonErrorCode.CONFLICT,
                "回调金额与支付意图不一致",
                Map.of("amount", "渠道实付金额或币种与支付意图不一致"));
    }

比对发生在“已成功直接返回”之前，任何金额不一致都不会被静默接受。
金额或币种不一致返回 409，渠道会按自己的策略重试，同时平台日志保留告警。

## 4. 问题二：退款重试号不稳定

原流程：

1. `createRefund` 生成退款对象，ID 为 `X`。
2. 调用渠道，支付宝使用 `out_request_no=X`，微信使用 `out_refund_no=X`。
3. 渠道调用超时但实际成功，异常进入 `RefundFailureRecorder`。
4. 记录器新建失败退款，ID 为 `Y`，写入独立事务。
5. 定时重试按幂等键找到失败记录，用 `Y` 再退一次。

第一次实际已成功、第二次用不同退款号，渠道不会去重，产生二次退款。

修正：记录器接收首次调用渠道时使用的退款 ID：

    refundFailureRecorder.record(intent, refund.getId(), amount, reason,
            idempotencyKey, message);

创建失败记录时使用该 ID：

    created.setId(refundId);

重试复用同一退款号，支付宝与微信按商户退款号幂等，重复请求返回原结果。
Stripe 退款同时增加：

    .header("Idempotency-Key", refund.getId().toString())

## 5. 问题三：手工渠道在生产可用

原实现 `@Component("manual")` 无条件注册，`PaymentService` 的固定白名单包含 `manual`，
托管结账请求未指定渠道时默认 `manual`，确认后直接成功。

修正：

    @Component("manual")
    @ConditionalOnProperty(prefix = "barezen.payments.manual", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public class ManualPaymentProvider implements PaymentProvider {

生产配置关闭：

    barezen:
      payments:
        manual:
          enabled: false

支付服务不再维护固定白名单，改为按实际注册的渠道校验：

    if (!paymentProviders.containsKey(provider)) {
        throw invalid("provider", "不支持的支付渠道");
    }

生产环境缺少 `manual` Bean 时：

1. 创建支付意图传 `provider=manual` 返回 400。
2. 不指定渠道时默认 `manual`，同样返回 400。
3. 托管结账不会再出现“未付款即成功”。

托管结账页同步调整：只有平台环境为 `dev` 时才显示“本地测试渠道”，生产默认不选中任何渠道，
未选择时前端直接提示“请选择支付渠道”。

## 6. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/java/.../provider/PaymentNotification.java
    ├── src/main/java/.../provider/AlipayProvider.java
    ├── src/main/java/.../provider/WechatProvider.java
    ├── src/main/java/.../provider/StripeProvider.java
    ├── src/main/java/.../provider/ManualPaymentProvider.java
    ├── src/main/java/.../service/PaymentService.java
    ├── src/main/java/.../service/RefundFailureRecorder.java
    ├── src/main/java/.../web/InternalPaymentController.java
    ├── src/main/resources/application-prod.yml
    ├── src/test/java/.../provider/ChannelProviderTest.java
    ├── src/test/java/.../provider/StripeProviderTest.java
    ├── src/test/java/.../service/RefundFailureRecorderTest.java
    └── src/test/java/.../service/PaymentCallbackValidationTest.java

## 7. 测试

新增与更新：

1. 支付宝通知返回金额 9900、币种 CNY。
2. 支付宝通知 `app_id` 不匹配时返回空。
3. 微信通知返回金额与币种。
4. Stripe 通知返回金额与币种。
5. Stripe 时间戳超过 5 分钟返回空。
6. Stripe 报文被篡改返回空。
7. 回调金额小于支付意图返回 409，支付状态不变，不发事件。
8. 回调币种不同返回 409。
9. 金额币种一致时置为成功并发布事件。
10. 未注册 `manual` 时创建支付意图返回 400。
11. 退款失败记录保留首次退款号。

## 8. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl :barezen-payment-service -am test

## 9. 预期输出

支付模块 45 个测试通过（含后续 b6f0472 新增的占位币种用例）：

    tests=45
    failures=0
    errors=0

全量 `./mvnw verify` 为 BUILD SUCCESS，408 个测试通过。

## 10. 手工验证

1. 用 dev profile 启动，手工渠道可用，结账页显示“本地测试渠道”。
2. 用 prod profile 启动支付服务，`POST /internal-api/v1/payments/intents` 传 `provider=manual` 返回 400。
3. 构造金额不同的支付宝通知，即使签名正确，回调返回 409，支付状态保持待确认。
4. 构造过期时间戳的 Stripe 通知，返回 400。
5. 触发一次退款失败后检查失败记录 ID，重试请求中的渠道退款号与首次一致。
6. 托管结账页在生产环境不再默认选中手工渠道。

## 11. 设计取舍

1. 金额严格相等，不做容差。支付金额是整数最小单位，容差只会扩大攻击面。
2. 支付宝只校验 `app_id`，未强制 `seller_id`。`app_id` 已绑定收款主体，签名由支付宝私钥生成，
   增加 `seller_id` 可作为后续加固项。
3. Stripe 采用 5 分钟时间窗，符合官方对重放防护的建议。
4. 手工渠道用配置开关而不是 `@Profile`，部署时可以用一个环境变量明确开启，
   不必依赖 profile 组合。
5. 回调不一致返回 409 而不是 400，便于渠道区分“报文格式错误”和“业务校验失败”。

## 12. 对应提交

    48f1992 fix: 校验支付回调金额并限制手工渠道

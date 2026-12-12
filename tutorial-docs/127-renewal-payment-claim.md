# 第 127 步：续费支付意图原子占用

上线审计 P0-2：初次结账使用的支付意图可以被再次提交为续费引用，产生免费周期
与 PAID 账单。根因是续费只比对订阅上记录过的引用，而结账完成时没有把引用写入
订阅；续费还是「先顺延周期、后关联支付意图」，关联失败只记日志。

## 1. 结账引用写入订阅

`completeCheckoutSession` 创建订阅时同时写入：

1. `lastPaymentReference` = 本次结账支付引用；
2. `renewedWithPaymentReferences` 加入同一引用。

这样即使支付意图侧的关联缺失，同一引用在续费入口也会被识别为已使用。

## 2. 续费先占用再顺延

1. 支付服务新增 `POST /internal-api/v1/payments/intents/{id}/renewal-claim`
   （`PAYMENT.WRITE`）：
   - 悲观锁读取意图；
   - 状态必须是 SUCCEEDED；
   - `subscriptionId` 非空直接 409，不再把「已关联同一订阅」当作幂等成功；
   - 通过后写入 `subscriptionId` 并返回。
2. 订阅服务客户端新增 `PaymentClient.claimForRenewal`。
3. `CheckoutService.renewSubscription` 改为：校验金额币种 → **claimForRenewal** →
   `renewSubscription`。占用失败直接返回 409，周期、事件、账单、权益都不会产生；
   删除了原来把关联失败吞成日志的 `try/catch`。

## 3. 文件

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/InternalPaymentController.java

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/PaymentClient.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/RestPaymentClient.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/CheckoutService.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionService.java

    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentApiTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/service/CheckoutRenewTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionApiTest.java

## 4. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-subscription-service,backend/services/barezen-payment-service test

结果：

    subscription  76 个测试，0 失败（新增续费顺序与引用复用用例）
    payment       95 个测试，0 失败（新增 renewal-claim 幂等用例）
    BUILD SUCCESS

容器验证（manual 渠道）：

1. 结账支付 200，得到订阅。
2. 使用结账支付意图作为续费引用：返回 **409 COMMON_CONFLICT**，周期不变。
3. 新建支付意图并确认后用作续费：返回 **200 ACTIVE**，周期顺延。
4. `claimForRenewal` 的单元用例覆盖同一意图二次占用与跨订阅占用，均 409。

## 5. 对应提交

- fix: 续费先原子占用支付意图再顺延周期
- docs: 补充续费支付占用教程

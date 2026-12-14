# 第 128 步：内部完成结账必须验证支付

上线审计 P0-11：管理端 `/admin-api/v1/subscriptions/checkout-sessions/{id}/complete`
此前接受任意字符串作为支付引用，无需真实付款即可创建 ACTIVE 订阅；
billing 对订阅创建事件直接生成 PAID 账单，等于可以无中生有收款。

## 1. 完成校验

`/complete` 改为走 `CheckoutService.completeCheckoutSession`：

1. 会话已 COMPLETED 时保持幂等，直接返回既有订阅，不再重复校验。
2. 支付引用必须是支付意图 ID，且意图状态为 SUCCEEDED。
3. 意图必须未关联订阅（`subscriptionId` 为空），已被结账或续费占用的
   意图返回 409。
4. 意图客户与结账客户一致；金额、币种与目录当前价格一致。
5. 校验通过后创建订阅并关联意图；重复调用走幂等分支。

支付客户端 `claimForRenewal`（第 127 步）在续费路径同样被强化：
409 映射为 `COMMON_CONFLICT`「支付意图已被使用」，不再折叠成 503。

## 2. 测试

1. `SubscriptionApiTest`：
   - 未支付意图（REQUIRES_CONFIRMATION）完成结账返回 409；
   - 已占用意图（subscriptionId 已设置）返回 409；
   - 结账使用的引用不能再次用于续费，周期保持不变；
   - 完成结账的引用统一改为 UUID 形态，与非 UUID 引用被拒绝的行为一致。
2. 全模块 78 个测试通过。

## 3. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/CheckoutService.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/RestPaymentClient.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/InternalSubscriptionController.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionApiTest.java

## 4. 容器验证

    POST /admin-api/v1/subscriptions/checkout-sessions/{id}/complete

| 场景 | 结果 |
|---|---|
| 随机 UUID 引用（无支付意图） | 409 COMMON_CONFLICT |
| REQUIRES_CONFIRMATION 意图 | 409 |
| 已占用意图（关联过其他订阅） | 409 |
| 确认成功的 9900/CNY 意图 | 200，订阅 ACTIVE |
| 已完成会话重复调用 | 200，同一订阅 |
| 用结账意图续费 | 409 COMMON_CONFLICT |
| 新意图续费 | 200 ACTIVE |

## 5. 对应提交

- fix: 内部完成结账必须验证成功支付意图
- docs: 补充完成结账支付校验教程

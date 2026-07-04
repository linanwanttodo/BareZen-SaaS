# 第 84 步：续费价格、Webhook 重放与权益生命周期修正

本步处理三个生命周期缺口：归档价格导致续费静默不出账、Webhook 投递
耗尽后无法补投、订阅终止后权益仍保持 ACTIVE。

## 1. 续费沿用归档价格

价格归档后，目录服务返回 `active=false`。账单服务此前对 `!active` 直接跳过，
持有旧价格的存量订阅续费时不出账单。

修复：

1. `SubscriptionInvoiceCommand` 增加 `archivedPriceAllowed`。
2. `SubscriptionInvoiceListener` 在 `subscription.subscription.renewed` 时置为 true。
3. `SubscriptionInvoiceService` 在 `!active && !archivedPriceAllowed` 时才跳过；
   续费沿用归档价格并记录日志。

新订阅仍要求 ACTIVE 价格，归档价格只对已持有该价格的订阅生效。

> 第 102 步澄清：出账侧对 created 与 renewed 一致放行归档价格。
> 新购归档价的拦截在结账完成侧；支付成功后价格才被归档的竞态必须照常出账，
> 因此监听器不是定价闸门，`archivedPriceAllowed` 标志已随死分支移除。

## 2. Webhook 耗尽后重放

投递达到最大次数后状态为 `EXHAUSTED`，此前 `retry` 直接返回 409，
运维无法补投。

修复：`retryDelivery` 对 `EXHAUSTED` 记录重置为 `PENDING`、
`attempts=0`、清空错误与下次时间，再走一次投递。已投递记录仍然拒绝重试。

## 3. 权益生命周期

权益监听器此前只处理 `created` 与 `renewed`，取消、过期、暂停后
`customer_entitlements` 仍为 ACTIVE，只靠时间窗自然失效。

修复：

1. `subscription.subscription.canceled`、`expired`、`paused`
   撤销该客户当前有效权益（状态置 `REVOKED`）。
2. `subscription.subscription.resumed` 重新授予，恢复暂停或撤销后的权益。
3. 事件队列已绑定 `subscription.subscription.*`，无需修改拓扑。

## 4. 测试

1. `SubscriptionInvoiceServiceTest` 新增 2 个用例：
   续费归档价格生成账单；新订阅归档价格跳过。
2. `WebhookApiTest` 的耗尽用例改为断言重放后回到 `RETRYING`、计数归 1。
3. 新增 `SubscriptionEntitlementListenerTest` 4 个用例：
   created 授予、canceled/paused 撤销、无关事件忽略。

## 5. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"

    ./mvnw -pl backend/services/barezen-billing-service -am test
    ./mvnw -pl backend/services/barezen-webhook-service -am test
    ./mvnw -pl backend/services/barezen-entitlement-service -am test
    ./mvnw verify

## 6. 预期输出

全量 449 个测试通过。

## 7. 手工验证

1. 归档当前价格后对存量订阅触发续费事件：仍生成账单，金额取归档价格。
2. 新结账使用归档价格：拒绝购买。
3. Webhook 投递失败到耗尽后调用 retry：回到重试状态并开始新一轮计数。
4. 订阅立即取消或进入过期：客户有效权益变为 `REVOKED`；恢复订阅后重新授予。

## 8. 设计取舍

1. 归档价格只对续费放行。新购仍必须 ACTIVE，避免通过归档价绕过定价。
   （第 102 步澄清：该约束由结账完成侧保证；出账侧对已支付订阅统一放行，
   否则价格在支付成功与完成之间被归档的竞态会漏出账单。）
2. Webhook 重放重置计数而不是无限追加。每次重放给予完整重试预算，
   避免历史失败拖累新一轮。
3. 暂停即撤销权益，恢复再授予。暂停期间不应继续使用付费功能。
4. 撤销只改状态不删记录，保留审计与历史。

## 9. 对应提交

    2f33172 fix: 续费沿用归档价格
    4dead02 fix: Webhook 投递耗尽后支持重放
    67422ce fix: 权益随订阅暂停取消过期撤销

# 第 176 步：停用客户禁止续费并允许试用订阅恢复

处理审计 A-057、A-058。

A-057：`canScheduleCancel` 允许 ACTIVE 和 TRIALING 在周期末取消，但
`canResume` 只允许 ACTIVE；试用订阅误设取消后无法恢复，到期会被直接取消。
A-058：续费、暂停、恢复等写操作没有校验客户状态，客户被置为 DISABLED 后
仍可续费并再次产生 PAID 账单与权益。

## 1. 修复

1. `SubscriptionRules.canResume` 接受 ACTIVE 或 TRIALING 且
   `cancelAtPeriodEnd=true`；`resumeSubscription` 对未计划取消的
   ACTIVE/TRIALING 保持幂等返回。
2. `SubscriptionService.requireActiveCustomer` 增加带场景提示的重载
   （默认仍为“停用客户不能发起支付”）。
3. 以下写操作增加客户 ACTIVE 校验，停用客户返回 409：
   - `CheckoutService.renewSubscription`：在占用支付意图前校验，避免停用客户
     的支付被关联到订阅；
   - `SubscriptionService.renewSubscription`：服务层兜底；
   - `SubscriptionService.pauseSubscription`；
   - `SubscriptionService.resumeSubscription`；
   - `SubscriptionService.resumePausedSubscription`。

## 2. 测试

1. `SubscriptionRulesTest`：TRIALING 计划取消可恢复，未计划取消不可恢复。
2. `SubscriptionApiTest` 新增：
   - TRIALING 周期末取消后调用 resume 返回 200，状态仍为 TRIALING，
     `cancelAtPeriodEnd=false`；
   - 停用客户续费返回 409；
   - 停用客户不能恢复暂停订阅、不能恢复周期末取消、不能暂停订阅（均 409）。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-subscription-service test

subscription 87 个测试全部通过。

## 4. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionRules.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionService.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/CheckoutService.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/service/SubscriptionRulesTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionApiTest.java

## 5. 对应提交

- fix: 停用客户禁止续费并允许试用订阅恢复

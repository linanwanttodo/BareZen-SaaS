# 第 178 步：权益扣减明确订阅选择规则

审计 A-070 / M-14：客户同一功能存在多个订阅的权益时，`consume` 调用
`findActiveForUpdate` 后直接 `findFirst`，查询只按 `periodStart desc` 排序，
没有说明扣减落在哪个订阅的权益上，与按订阅隔离的目标冲突。

## 1. 修复

1. `ConsumeEntitlementRequest` 增加可选 `subscriptionId`：
   - 传入时只在该订阅授予的当前有效权益中扣减；
   - 不传时使用确定的默认规则：**最早到期优先**（`periodEnd asc`），到期时间
     相同再按 `periodStart asc`、`id asc`。
2. 仓储 `findActiveForUpdate` 的排序改为上述默认规则；新增
   `findActiveBySubscriptionForUpdate`，按 `subscriptionId` 过滤并保持悲观锁。
3. `EntitlementService.consume` 根据请求是否带 `subscriptionId` 选择对应查询，
   找不到有效权益仍返回 404。

## 2. 测试

`EntitlementApiTest` 新增两个用例：

- 不传 `subscriptionId` 时，两份不同到期时间的权益中扣减先到期的那一份；
- 传入 `subscriptionId` 时只扣减指定订阅的权益，另一个订阅不受影响；
  传入不存在的 `subscriptionId` 返回 404。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-entitlement-service test

entitlement 63 个测试全部通过。

## 4. 文件

    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/web/ConsumeEntitlementRequest.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/grant/CustomerEntitlementRepository.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/service/EntitlementService.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/EntitlementApiTest.java

## 5. 对应提交

- fix: 权益扣减明确订阅选择规则

# 第 120 步：开放 API 列表改用数据库分页

上线体检记录：开放 API 的订阅、账单与权益列表都是先全量加载再在内存里
`subList` 切片。数据量增长后每次请求都会把该客户的全部行读进堆内存，
既慢又占内存。本步改为数据库分页。

## 1. 订阅列表

1. `OpenSubscriptionController` 改为调用分页方法，响应头取 `Page` 的总数与页码。
2. 删除只服务于内存切片的 `SubscriptionService.listSubscriptionsByCustomer(UUID)`
   与控制器里的 `paged(List, int, int)` 辅助方法。

## 2. 账单列表

1. `InvoiceRepository` 增加按租户与客户的分页查询，排序与原来一致。
2. `BillingService` 新增分页方法，`OpenBillingController` 改用它。
3. 删除只被内存切片使用的 `listInvoicesByCustomerAndTenant` 列表方法。

## 3. 权益列表

1. `CustomerEntitlementRepository` 增加按租户、客户、状态与「当前时刻落在周期内」
   的分页查询；排序仍是周期起点倒序加主键升序，保证跨页稳定。
2. 查询条件补上 `periodStart <= now`，与原来 `isUsable` 的语义一致，
   避免未来周期的权益提前出现在开放接口。
3. 删除旧的 `listEntitlementsForTenant` 与 `findEffectiveByCustomer`，
   单元测试改为验证分页方法，覆盖租户过滤、空结果与仓库顺序保持。

## 4. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/OpenSubscriptionController.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionService.java

    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/invoice/InvoiceRepository.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/service/BillingService.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/OpenBillingController.java

    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/grant/CustomerEntitlementRepository.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/service/EntitlementService.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/web/OpenEntitlementController.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/service/EntitlementServiceEffectiveSetTest.java

## 5. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/services/barezen-subscription-service test
    ./mvnw -o -pl backend/services/barezen-billing-service test
    ./mvnw -o -pl backend/services/barezen-entitlement-service test
    ./mvnw -o -B verify

结果：

    subscription  73 个测试，0 失败
    billing       48 个测试，0 失败
    entitlement   54 个测试，0 失败
    全量 verify   BUILD SUCCESS

代码库中已无 `subList` 内存切片。

## 6. 已知限制

1. 分页总数使用 `count` 查询，数据量大时仍有一次额外计数开销，可后续改为
   估算或游标分页。
2. 管理端部分列表仍按客户维度查询，未改为租户维度分页。

## 对应提交

| 提交 | 说明 |
|---|---|
| 03c34e9 | perf: 开放 API 列表改用数据库分页 |
| （本教程提交） | docs: 补充分页优化教程 |
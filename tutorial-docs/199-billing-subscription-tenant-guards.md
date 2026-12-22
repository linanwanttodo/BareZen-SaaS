# 第 199 步：账单与订阅资源补租户归属校验

审计 A-021 残留：支付资源已按归属租户校验，但账单与订阅内部接口仍有按 ID
读取或修改其他租户资源的路径，按客户查询的列表也未过滤不可见租户。

## 1. 改动

账单 `InternalBillingController`：

- 创建账单、租户统计与趋势显式校验请求租户。
- 按编号查询账单与按 ID 查询账单统一校验资源所属租户。
- 添加明细、删除明细、定稿、登记付款、作废在修改前先加载账单并校验租户。
- 按客户分页查询账单时用 `ResourceTenantGuard.hasAccess` 过滤不可见租户，
  发生过滤时同步调整 `X-Total-Count`。

订阅 `InternalSubscriptionController`：

- 创建客户、创建结账会话、租户统计、租户客户列表与按邮箱查询显式校验租户。
- 更新客户前校验客户所属租户。
- 查询与完成结账会话前校验会话所属租户。
- 取消、续费、恢复、暂停、恢复暂停、到期处理与过期在修改前校验订阅所属租户。
- 按客户分页查询订阅时过滤不可见租户并调整 `X-Total-Count`。

两个控制器统一通过 `tenantGuard.ifAvailable` 调用 `requireAccess`：非成员返回
404，不泄露资源是否存在；管理员与不带调用者头的内部调用放行。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-billing-service test
    ./mvnw -o -B -pl backend/services/barezen-subscription-service test

结果：账单 64 个测试、订阅 96 个测试全部通过。新增
`BillingTenantIsolationTest`（6 个用例）与 `SubscriptionTenantIsolationTest`
（7 个用例），覆盖非成员创建、读取、修改、定稿、删除、取消、续费、暂停、
恢复、完成结账与过期均失败且状态不变，成员与平台管理员放行，按客户列表
过滤跨租户记录并返回正确总数。

## 3. 文件

    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/web/InternalBillingController.java
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/BillingTenantIsolationTest.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/InternalSubscriptionController.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionTenantIsolationTest.java

## 4. 对应提交

- fix: 账单与订阅资源补租户归属校验

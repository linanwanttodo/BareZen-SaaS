# 第 203 步：用量与权益接口补租户归属校验

安全说明残留：用量与权益接口此前只依赖参数级租户拦截器。用量事件与作废接口
没有租户参数，`Gauge` 无法通过拦截器判断归属，任意已登录成员可按 ID 读取或作废
其他租户的计量项与用量事件；权益接口也应在本服务内显式校验目标租户。

## 1. 改动

用量 `InternalUsageController`：

- 注入 `ResourceTenantGuard`，创建计量项与列出计量项时显式校验请求租户。
- 按 ID 查询计量项后校验资源所属租户。
- 上报用量事件前按 `meterId` 加载计量项并校验租户；列表、聚合查询前同样校验计量项归属。
- 作废事件前先通过新增的 `UsageService.findEvent` 查询事件，按事件所属计量项校验租户后再作废。
- 保留参数校验先后顺序：列表与聚合先解析全部参数，再做归属校验。

权益 `InternalEntitlementController`：

- 功能项、套餐功能、权益列表、检查与消费接口显式校验 `tenantId` 查询参数；
- 授权接口在既有查询参数与请求体租户一致性检查后显式校验路径租户。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-usage-service test
    ./mvnw -o -B -pl backend/services/barezen-entitlement-service test

结果：用量 44 个测试、权益 66 个测试全部通过。新增 `UsageTenantIsolationTest`
（4 个用例）覆盖非成员创建/读取/列出计量项与上报/作废/查询/聚合事件均返回 404
且状态不变、成员与平台管理员放行；新增 `EntitlementTenantIsolationTest`
（3 个用例）覆盖非成员功能项、套餐绑定、授权、检查与消费均返回 404、
成员与平台管理员放行。

## 3. 文件

    backend/services/barezen-usage-service/src/main/java/com/barezen/saas/usage/service/UsageService.java
    backend/services/barezen-usage-service/src/main/java/com/barezen/saas/usage/web/InternalUsageController.java
    backend/services/barezen-usage-service/src/test/java/com/barezen/saas/usage/UsageTenantIsolationTest.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/web/InternalEntitlementController.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/EntitlementTenantIsolationTest.java

## 4. 对应提交

- fix: 用量与权益接口补租户归属校验

# 第 113 步：权益按租户隔离

第 112 步把目录改成每租户自有后，功能项与套餐绑定仍是全平台共享：
`features.code` 全局唯一，租户 A 定义的功能会出现在租户 B 的套餐绑定列表里。
本步把权益侧也改成每租户自有，与目录保持一致。

## 1. 数据模型

1. `features` 与 `plan_features` 增加 `tenant_id`（迁移 V6），存量数据归到
   平台保留租户 `00000000-0000-0000-0000-0000000000f1`。
2. `features.code` 由全局唯一改为 `(tenant_id, code)` 唯一；不同租户可以使用
   相同功能编码。
3. `customer_entitlements` 的唯一约束由 `(customer_id, feature_code, period_start)`
   改为带租户的组合，防止同一客户 ID 在不同租户下互相覆盖。
4. 实体同步：`FeatureEntity`、`PlanFeatureEntity` 增加 `tenantId` 字段。

## 2. 接口与归属校验

1. 权益内部接口全部带 `tenantId` 查询参数：创建功能、功能列表、功能详情、
   套餐绑定、套餐列表、授权、客户权益分页、检查、消费。
2. 功能项按租户读取，跨租户功能按不存在处理。
3. 套餐功能绑定按 `(tenant_id, plan_id)` 查询；订阅授予与暂停恢复按订阅所属
   租户读取套餐功能，跨租户套餐不会被授予权益。
4. 检查与消费按租户过滤权益行，跨租户客户 ID 不会读到其他租户的配额。

## 3. 种子

`V2__entitlement_seed.sql` 的演示功能项与套餐绑定补上平台保留租户，
`ON CONFLICT` 目标改为按主键，避免引用已删除的唯一约束。

## 4. 前端

1. `api-client` 的权益方法全部增加 `tenantId` 参数。
2. `shared-types` 的 `FeatureView`、`PlanFeatureView` 增加 `tenantId`。
3. 管理台权益页增加租户选择器；手工授权表单去掉单独的租户 ID 输入，
   统一使用当前选中租户。

## 5. 文件

    backend/services/barezen-entitlement-service/src/main/resources/db/migration/V6__entitlement_tenant_scope.sql
    backend/services/barezen-entitlement-service/src/main/resources/db/seed/V2__entitlement_seed.sql
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/feature/FeatureEntity.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/feature/FeatureRepository.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/plan/PlanFeatureEntity.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/plan/PlanFeatureRepository.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/grant/CustomerEntitlementRepository.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/service/EntitlementService.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/service/SubscriptionEntitlementService.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/web/InternalEntitlementController.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/web/FeatureView.java
    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/web/PlanFeatureView.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/EntitlementApiTest.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/SubscriptionEntitlementServiceTest.java

    frontend/packages/api-client/src/index.ts
    frontend/packages/shared-types/src/index.ts
    frontend/apps/admin-console/src/pages/EntitlementsPage.vue

    docs/API.md
    docs/DATABASE.md

## 6. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/services/barezen-entitlement-service test
    ./mvnw -o -B verify
    cd frontend && pnpm -r typecheck && pnpm -r test

结果：

    entitlement  54 个测试，0 失败
    全量 verify   BUILD SUCCESS
    前端          typecheck 与 37 个单元测试通过

新增覆盖：不同租户各自定义功能项、开放权益按租户过滤、跨租户检查与消费
按不存在处理。既有用例改为统一使用同一租户，验证授权与消费链路不变。

## 7. 已知限制

1. 权益权限点 `ENTITLEMENT.READ/WRITE` 仍是全局的，未做租户级授权。
2. `plan_features` 的租户来自请求参数，未校验套餐本身是否属于该租户；
   套餐归属由目录服务保证，跨租户套餐在授予时查不到功能。
3. 退款撤销权益仍按订阅 ID 处理，不依赖租户。

## 对应提交

| 提交 | 说明 |
|---|---|
| 64bd00b | feat: 权益按租户隔离 |
| （本教程提交） | docs: 补充权益租户隔离教程 |
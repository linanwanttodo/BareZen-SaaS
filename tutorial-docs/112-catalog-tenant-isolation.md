# 第 112 步：目录按租户隔离

第 111 步之后，目录仍是全平台共享模型：产品编码全局唯一，任何租户都能看到
并购买其他租户的产品。本步把目录改为每租户自有，同时保留平台自用目录：
平台自身的目录挂在平台保留租户下，与第三方租户共用同一套表和接口，但互不可见。

## 1. 数据模型

1. `products`、`plans`、`prices` 三张表都增加 `tenant_id`（迁移 V5）。
2. 迁移把存量数据归到平台保留租户 `00000000-0000-0000-0000-0000000000f1`，
   再置为非空；产品编码由全局唯一改为 `(tenant_id, code)` 唯一。
3. 实体上的列级 `unique = true` 同步移除，JPA 建表与迁移保持一致：
   `products` 使用 `@UniqueConstraint(uk_products_tenant_code)`。
4. 平台保留租户常量放在契约模块 `PlatformTenant.PLATFORM_TENANT_ID`，
   身份服务的注册验证邮件也改用该常量，不再各自硬编码。

## 2. 接口与归属校验

1. 目录内部接口全部带 `tenantId` 查询参数：创建产品、查产品、列表、详情、
   创建套餐、套餐列表、创建价格、价格列表、归档价格、生效价格、结账详情。
2. 服务层读取时按租户过滤，跨租户的对象按不存在处理（404），错误文案不
   透露其他租户对象是否存在。
3. 订阅服务与账单服务的目录客户端增加租户参数，结账、出账、续费时按
   会话或订阅所属租户查询目录，跨租户套餐不会被结算。

## 3. 种子与迁移版本

`db/seed` 与 `db/migration` 共用 Flyway 版本号空间。目录种子原来占用
V2，与迁移 V2 冲突后无法加载，现改为 `V6__catalog_seed.sql`；种子的
`ON CONFLICT` 目标改为按主键，避免引用已不存在的唯一约束。

## 4. 前端

1. `api-client` 的目录方法增加 `tenantId` 参数，`shared-types` 的
   `ProductView`、`PlanView`、`PriceView` 增加 `tenantId` 字段。
2. 管理台产品目录页增加租户选择器，切换租户后重新加载该租户的产品列表，
   创建产品、套餐、价格都带上当前租户。

## 5. 文件

    backend/contracts/barezen-api-contracts/src/main/java/com/barezen/saas/contracts/api/platform/PlatformTenant.java

    backend/services/barezen-catalog-service/src/main/resources/db/migration/V5__catalog_tenant_scope.sql
    backend/services/barezen-catalog-service/src/main/resources/db/seed/V6__catalog_seed.sql
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/product/ProductEntity.java
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/product/ProductRepository.java
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/plan/PlanEntity.java
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/price/PriceEntity.java
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/catalog/CatalogService.java
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/web/InternalCatalogController.java
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/web/ProductView.java
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/web/PlanView.java
    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/web/PriceView.java
    backend/services/barezen-catalog-service/src/test/java/com/barezen/saas/catalog/CatalogApiTest.java
    backend/services/barezen-catalog-service/src/test/java/com/barezen/saas/catalog/CatalogMigrationPostgresIT.java

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/CatalogClient.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/RestCatalogClient.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/CheckoutService.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/client/CatalogClient.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/client/CatalogClientConfiguration.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/service/SubscriptionInvoiceService.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/NotificationVerificationNotifier.java

    frontend/packages/api-client/src/index.ts
    frontend/packages/shared-types/src/index.ts
    frontend/apps/admin-console/src/pages/CatalogPage.vue

    docs/API.md
    docs/ARCHITECTURE.md
    docs/DATABASE.md

## 6. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/services/barezen-catalog-service verify
    ./mvnw -o -pl backend/services/barezen-subscription-service test
    ./mvnw -o -pl backend/services/barezen-billing-service test
    cd frontend && pnpm -r typecheck && pnpm -r test

结果：

    catalog     39 个单元 + 2 个迁移 IT，0 失败
    subscription 72 个测试，0 失败
    billing     48 个测试，0 失败
    前端 typecheck 与 37 个单元测试全部通过

新增用例覆盖：其他租户看不到本租户产品、其他租户可以使用相同产品编码、
其他租户的价格按不存在处理。迁移 IT 在真实 PostgreSQL 16 上验证 V5 迁移
与种子共同加载、演示产品归属平台保留租户。

## 7. 已知限制

1. 权益服务的 `features` 与 `plan_features` 仍按功能编码全局唯一，功能项
   本身是平台级定义，套餐绑定关系随套餐 ID 隔离；本步未改动。
2. 开放 API 创建结账会话时校验客户归属，但套餐与价格归属由目录按租户
   判定，租户不能引用其他租户的套餐。
3. 管理台目录页的租户选择器只列出有目录管理权限的租户；权限点本身仍是
   全局的 `CATALOG.READ` 与 `CATALOG.WRITE`。

## 对应提交

| 提交 | 说明 |
|---|---|
| d69187d | feat: 目录按租户隔离 |
| （本教程提交） | docs: 补充目录租户隔离教程 |
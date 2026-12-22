# 第 205 步：目录接口补显式租户归属校验

目录服务所有接口都带 `tenantId` 查询参数，并依赖参数级租户拦截器。与账单、
订阅、用量、权益、Webhook 与通知保持一致，在控制器内再按 `ResourceTenantGuard`
显式校验调用者可访问该租户，避免拦截器关闭或配置偏差时越权读写产品、套餐与价格。

## 1. 改动

- `InternalCatalogController` 注入 `ResourceTenantGuard`，新增 `requireTenant`
  在解析 `tenantId` 后立即校验归属，覆盖产品创建/查询/详情、套餐创建/列表、
  价格创建/列表/归档、生效价格与结账详情全部接口。
- 非成员返回 404，成员与平台管理员放行。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-catalog-service test

结果：42 个测试全部通过。新增 `CatalogTenantIsolationTest`（3 个用例）覆盖
非成员创建/读取/详情/套餐/价格/归档/生效价格/结账详情均返回 404 且价格状态不变，
成员与平台管理员放行。

## 3. 文件

    backend/services/barezen-catalog-service/src/main/java/com/barezen/saas/catalog/web/InternalCatalogController.java
    backend/services/barezen-catalog-service/src/test/java/com/barezen/saas/catalog/CatalogTenantIsolationTest.java

## 4. 对应提交

- fix: 目录接口补显式租户归属校验

# 第 121 步：租户级授权校验

上线体检记录：权限点只校验「有没有某个功能权限」，不校验「这个功能作用在哪个
租户」。非管理员只要拿到 `CATALOG.READ` 等权限，就可以带任意 `tenantId`
读取其他租户的数据。本步增加租户级授权。

## 1. 拦截器

新增 `TenantAuthorizationInterceptor`：

1. 认证关闭（dev 默认）时直接放行，行为与之前一致。
2. 没有 `X-BareZen-User-Id` 的内部调用交给权限点拦截器处理，本拦截器不重复拦截。
3. `ADMIN` 或 `PLATFORM_ADMIN` 角色可以访问任意租户。
4. 其他调用者按目标租户校验成员关系，非成员返回 404，错误文案不透露资源是否存在。
5. 目标租户按优先级解析：查询参数 `tenantId`、请求参数 `tenantId`、
   租户服务路径前缀 `/internal-api/v1/tenants/{id}` 中的 `id`。

## 2. 成员关系解析

1. `TenantMembershipResolver` 接口由各服务提供实现。
2. `TenantMembershipHttpClient` 调用租户服务新接口
   `GET /internal-api/v1/tenants/{tenantId}/members/{userId}/membership`；
   404 按非成员处理，连接失败或 5xx 抛 503，避免把依赖故障折叠成放行。
3. 租户服务自己用 `LocalTenantMembershipConfiguration` 直接查本地成员表，
   不回环调用自身接口。

## 3. 开关与部署

1. `barezen.tenant-scope.enforcement-enabled` 控制是否注册拦截器，默认 false，
   避免误伤未改造的服务。
2. `TenantScopeAutoConfiguration` 只在开关为 true 时注册解析器与拦截器；
   拦截器注册在权限点拦截器之后。
3. dev profile 的 `authentication-enabled` 改为可被
   `BAREZEN_SECURITY_AUTH_ENABLED` 覆盖，便于在本地验证授权。
4. compose 为全部后端服务转发 `BAREZEN_SECURITY_AUTH_ENABLED`、
   `BAREZEN_TENANT_SCOPE_ENFORCEMENT` 与 `BAREZEN_TENANT_URI`；
   生产覆盖文件把租户校验强制设为 true。

## 4. 文件

    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantAuthorizationInterceptor.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantMembershipResolver.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantMembershipHttpClient.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantScopeAutoConfiguration.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/PermissionInterceptorConfiguration.java
    backend/platform/barezen-common-web/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
    backend/platform/barezen-common-web/src/test/java/com/barezen/saas/common/web/security/TenantAuthorizationInterceptorTest.java

    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/web/InternalTenantController.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantService.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/config/LocalTenantMembershipConfiguration.java

    backend/services/*/src/main/resources/application.yml
    backend/services/*/src/main/resources/application-dev.yml
    backend/gateway/barezen-gateway/src/main/resources/application-dev.yml
    infrastructure/docker-compose.yml
    infrastructure/docker-compose.prod.yml

## 5. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/platform/barezen-common-web test
    ./mvnw -o -pl backend/services/barezen-tenant-service test
    ./mvnw -o -B verify

结果：

    common-web   28 个测试，0 失败（新增 6 个拦截器用例）
    tenant       34 个测试，0 失败
    全量 verify  BUILD SUCCESS

端到端验证（本地把认证与租户校验都打开）：

1. 管理员访问任意租户目录：200。
2. 新建只读角色并绑定 `CATALOG.READ` 的用户，加入租户 A：
   - 访问租户 A 目录：200；
   - 访问其他租户目录：404 `COMMON_NOT_FOUND`。

验证完成后恢复 dev 默认（认证关闭、租户校验关闭）。

## 6. 已知限制

1. 请求体里的 `tenantId` 不参与解析：拦截器在 Jackson 反序列化之前执行，
   读不到 JSON 体。当前所有管理端与开放 API 都使用查询参数或路径变量，
   新增接口需要沿用该约定。
2. 成员关系没有缓存，每次请求都会调用一次租户服务；生产可加短 TTL 缓存。
3. 租户服务自身的路径变量解析只在 `/internal-api/v1/tenants/{id}` 前缀生效。

## 对应提交

| 提交 | 说明 |
|---|---|
| aeff3dc | feat: 增加租户级授权校验 |
| e7ba317 | build: 租户授权开关接入部署配置 |
| （本教程提交） | docs: 补充租户级授权教程 |
# 第 194 步：租户拦截器解析 JSON 请求体 tenantId

审计 A-010 / A-021 / A-026：多数创建接口把目标租户写在 JSON 请求体里，
`TenantAuthorizationInterceptor` 只读取查询参数与路径变量，请求体分支又误读
查询参数，导致开启租户校验后这些接口仍可跨租户写入。

## 1. 改动

1. `barezen-common-web` 新增 `TenantRequestBodyFilter`：
   - 对 `application/json` 请求一次性读取请求体并包装为可重复读取；
   - 解析顶层 `tenantId` 字符串写入请求属性
     `barezen.request.body.tenantId`，控制器读取到的请求体保持不变；
   - 非 JSON 或非法 JSON 不拦截，交给原参数校验。
2. `BareZenWebAutoConfiguration` 注册该过滤器。
3. `TenantAuthorizationInterceptor.resolveTenantId` 同时读取查询参数、路径
   `/tenants/{id}` 段与请求体 tenantId：
   - 任两处同时出现且不一致返回 400 `COMMON_INVALID_ARGUMENT`；
   - 请求体 tenantId 格式非法同样返回 400；
   - 最终租户按成员关系校验，非成员返回 404。
4. 测试：新增 `TenantRequestBodyFilterTest`（提取 tenantId、正文仍可读取、
   无 tenantId、非法 JSON），拦截器测试补充请求体越权拒绝、本租户放行、
   路径/查询与请求体不一致、非法 tenantId。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/platform/barezen-common-web test
    ./mvnw -o -B -pl backend/services/barezen-billing-service,backend/services/barezen-payment-service,backend/services/barezen-subscription-service test

结果：common-web 50 个测试通过；billing 57、payment 107、subscription 88 个
单元测试通过，确认过滤后 JSON 请求体解析未受影响。

## 3. 文件

    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantRequestBodyFilter.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantAuthorizationInterceptor.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/autoconfigure/BareZenWebAutoConfiguration.java
    backend/platform/barezen-common-web/src/test/java/com/barezen/saas/common/web/security/TenantRequestBodyFilterTest.java
    backend/platform/barezen-common-web/src/test/java/com/barezen/saas/common/web/security/TenantAuthorizationInterceptorTest.java

## 4. 对应提交

- fix: 租户拦截器解析 JSON 请求体 tenantId

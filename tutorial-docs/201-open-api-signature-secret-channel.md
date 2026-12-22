# 第 201 步：修复开放 API 签名密钥校验链路

第 137 步为避免 `GET /internal-api/v1/tenants/applications/verify` 经管理路由
泄露签名密钥，让 `TenantService.verifyApiKey` 不再返回 `apiSecret`；但网关
`TenantApiKeyVerifier` 仍从同一响应读取 `apiSecret`，结果始终为 null，所有
新应用都退化为只校验 API Key，开放 API 请求签名实际未生效。

## 1. 改动

- 租户服务新增内部接口 `GET /internal-api/v1/open-api-applications/verify`：
  路径不挂在 `/internal-api/v1/tenants` 下，不会被网关 `/admin-api/v1/tenants/**`
  路由重写暴露；方法不标注 `@PermittedInternal`，开启认证后必须携带匹配的内部令牌。
- 新增 `ApplicationCredentialsView(id, tenantId, apiSecret)` 与
  `TenantService.verifySignatureKey`，只在该内部接口返回签名密钥原文。
- 原有管理侧校验接口继续返回脱敏视图，`apiSecret` 保持 null。
- 网关 `TenantApiKeyVerifier` 改调新内部接口，继续携带内部令牌。
- 补充两层测试：租户服务验证无内部令牌返回 403、带内部令牌返回签名密钥、
  旧接口仍不返回密钥；网关验证带签名密钥的应用缺少签名返回 401、正确签名放行，
  请求校验器测试桩同步改为新路径。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-tenant-service test
    ./mvnw -o -B -pl backend/gateway/barezen-gateway test

结果：租户服务 37 个测试全部通过（含 8 个权限测试），网关 99 个测试全部通过；
`GatewayAuthFilterTest` 新增签名缺失拒绝与正确签名放行用例。

## 3. 文件

    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantService.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/web/ApplicationCredentialsView.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/web/InternalOpenApiApplicationController.java
    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/TenantApiTest.java
    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/TenantPermissionTest.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/TenantApiKeyVerifier.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/TenantApiKeyVerifierTest.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/GatewayAuthFilterTest.java

## 4. 对应提交

- fix: 恢复开放 API 签名密钥校验链路

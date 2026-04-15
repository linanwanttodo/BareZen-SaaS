# 第 59 步：开放 API 与租户应用密钥

本步补齐开放 API：开发者应用创建时生成 API Key，网关校验后把租户与应用身份
写入内部请求头，开放接口只返回该应用所属租户的数据。

## 1. 本步目标

1. 应用创建时生成 `bz_live_` 前缀的 API Key，数据库只保存 SHA-256 哈希与前缀。
2. 创建响应返回一次明文 Key；列表只返回前缀，不再返回明文。
3. 租户服务提供内部 Key 校验接口。
4. 网关对 `/open-api/**` 强制校验 API Key，不受 dev 关闭 JWT 影响。
5. 校验通过后写入 `X-BareZen-Tenant-Id` 与 `X-BareZen-Application-Id`。
6. 新增开放身份探针 `GET /open-api/v1/me`。
7. 管理后台创建应用后展示一次性 API Key。

## 2. 非目标

1. 不实现 Key 轮换与吊销接口。
2. 不实现开放 API 的客户、订阅、用量端点。
3. 不实现 Key 级别权限与配额。
4. 不实现 Key 缓存。

## 3. 数据变化

    ALTER TABLE applications
        ADD COLUMN api_key_prefix varchar(16),
        ADD COLUMN api_key_hash varchar(64);

    CREATE UNIQUE INDEX uk_applications_api_key_hash
        ON applications (api_key_hash)
        WHERE api_key_hash IS NOT NULL;

明文格式：

    bz_live_<32 字节随机值的 Base64URL>

## 4. 接口

### 创建应用

    POST /admin-api/v1/tenants/{tenantId}/applications
    {"name":"开放应用"}

响应包含 `apiKey`、`apiKeyPrefix` 与 `clientId`。

### 校验 Key（内部）

    GET /internal-api/v1/tenants/applications/verify
    X-Api-Key: bz_live_...

成功返回应用视图；无效或停用返回 401。

### 开放身份

    GET /open-api/v1/me
    X-Api-Key: bz_live_...

返回：

    {"data":{"tenantId":"...","applicationId":"..."},"error":null}

## 5. 网关流程

1. 路径以 `/open-api/` 开头时先处理，不依赖 JWT 认证开关。
2. 从 `X-Api-Key` 或 `Authorization: Bearer` 提取 Key。
3. 调用租户服务校验，2 秒超时。
4. 失败或超时返回 401。
5. 成功写入租户与应用请求头，并移除客户端伪造的同名头。
6. 路由把 `/open-api/v1/me` 重写到 `/internal-api/v1/open/me`。

## 6. 新增或修改的文件

    backend/services/barezen-tenant-service/
    ├── src/main/resources/db/migration/V3__application_api_key.sql
    ├── src/main/java/.../application/TenantApplicationEntity.java
    ├── src/main/java/.../tenant/TenantService.java
    ├── src/main/java/.../web/ApplicationView.java
    ├── src/main/java/.../web/InternalTenantController.java
    └── src/main/java/.../web/OpenTenantController.java

    backend/gateway/barezen-gateway/
    ├── src/main/java/.../security/ApiKeyVerifier.java
    ├── src/main/java/.../security/TenantApiKeyVerifier.java
    ├── src/main/java/.../security/GatewayAuthFilter.java
    ├── src/main/resources/application.yml
    └── src/test/java/.../GatewayAuthFilterTest.java

    frontend/
    ├── packages/shared-types/src/index.ts
    └── apps/admin-console/src/pages/TenantsPage.vue

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-tenant-service,backend/gateway/barezen-gateway -am test

    cd frontend
    pnpm --filter @barezen/admin-console build

## 8. 预期输出

- 租户模块 11 个接口测试通过。
- 网关 28 个测试通过，新增开放 API 允许与拒绝用例。
- 全量 `./mvnw verify` 为 BUILD SUCCESS。

## 9. 实机验证

    # 创建租户与应用
    curl -X POST .../applications ...
    # 返回 apiKey

    curl http://127.0.0.1:8080/open-api/v1/me -H "X-Api-Key: bz_live_..."
    # {"data":{"tenantId":"...","applicationId":"..."}}

    curl -o /dev/null -w '%{http_code}' http://127.0.0.1:8080/open-api/v1/me
    # 401

    curl -o /dev/null -w '%{http_code}' ... -H 'X-Api-Key: wrong'
    # 401

实测无 Key 与错误 Key 均为 401，正确 Key 返回租户与应用 ID。

## 10. 安全要求

1. 明文 Key 只在创建响应出现一次，日志与列表不返回。
2. 数据库只保存 SHA-256 哈希，无法反推。
3. 开放 API 始终要求 Key，即使 dev 关闭 JWT。
4. 网关校验失败统一 401，不区分 Key 不存在与停用。
5. Key 不写入 URL、Cookie 或前端本地存储。

## 11. 已知限制

1. 没有 Key 轮换与吊销接口。
2. 没有调用频率限制与配额。
3. 网关每次请求都调用租户服务，未做本地缓存。
4. 开放 API 目前只有身份探针，业务端点待扩展。

## 12. 对应提交

    feat: 开放 API 与租户应用密钥
    372b190

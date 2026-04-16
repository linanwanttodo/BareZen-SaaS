# 第 61 步：应用密钥轮换与停用

本步补齐开放 API 密钥生命周期：应用密钥可以轮换，旧密钥立即失效；
应用可以停用，停用后所有请求返回 401。

## 1. 本步目标

1. 新增 `POST /admin-api/v1/tenants/{tenantId}/applications/{id}/rotate-key`。
2. 轮换返回新的明文 Key，旧 Key 立即失效。
3. 轮换只允许 ACTIVE 应用。
4. 新增 `POST /admin-api/v1/tenants/{tenantId}/applications/{id}/disable`。
5. 停用后内部校验返回 401。
6. 管理后台应用表格新增「轮换密钥」与「停用」操作。
7. 轮换结果在页面展示一次，并重新加载应用列表。

## 2. 非目标

1. 不实现密钥有效期。
2. 不实现多密钥并存与灰度切换。
3. 不实现恢复已停用应用。
4. 不实现操作审计。

## 3. 接口

### 轮换

    POST /admin-api/v1/tenants/{tenantId}/applications/{applicationId}/rotate-key

响应包含新的 `apiKey` 与 `apiKeyPrefix`，旧 Key 立即不可用。

### 停用

    POST /admin-api/v1/tenants/{tenantId}/applications/{applicationId}/disable

响应返回 DISABLED 应用视图，不返回明文 Key。

## 4. 新增或修改的文件

    backend/services/barezen-tenant-service/
    ├── src/main/java/.../tenant/TenantService.java
    ├── src/main/java/.../web/InternalTenantController.java
    └── src/test/java/.../TenantApiTest.java

    frontend/
    ├── packages/api-client/src/index.ts
    └── apps/admin-console/src/pages/TenantsPage.vue

## 5. 处理流程

1. 按租户与应用 ID 查询应用。
2. 应用不属于该租户时返回 404。
3. 轮换时要求 ACTIVE，生成新 Key 与哈希，覆盖旧哈希。
4. 停用时状态改为 DISABLED。
5. 网关校验只接受 ACTIVE 应用，旧 Key 与停用应用均返回 401。
6. 管理端轮换后展示一次新 Key 并刷新列表。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-tenant-service -am test

    cd frontend
    pnpm --filter @barezen/admin-console build

## 7. 预期输出

租户模块 12 个接口测试通过；全量 `./mvnw verify` 为 BUILD SUCCESS；
管理后台构建通过。

## 8. 手工验证

1. 创建应用并记录 Key。
2. 调用开放 API 成功。
3. 轮换 Key，旧 Key 调用返回 401，新 Key 成功。
4. 停用应用，新 Key 也返回 401。
5. 管理后台表格状态显示 DISABLED。

## 9. 设计取舍

1. 轮换直接覆盖哈希，不保留旧 Key，避免并存窗口。
2. 停用与轮换都校验租户归属，防止跨租户操作。
3. 列表永远不返回明文 Key。
4. 停用不删除记录，保留历史应用信息。

## 10. 已知限制

1. 没有密钥有效期与自动轮换。
2. 停用后不能恢复。
3. 轮换没有通知与审计。
4. 没有多密钥并行迁移能力。

## 11. 对应提交

    feat: 支持应用密钥轮换与停用
    dc2fcc3

# 第 65 步：应用操作审计

本步为开发者应用增加操作审计：创建、轮换密钥与停用都会写入审计表，
管理后台可以按应用查看操作人与时间。

## 1. 本步目标

1. 新增 `application_audit_logs` 表与索引。
2. 创建应用记录 `CREATED`。
3. 轮换密钥记录 `KEY_ROTATED`。
4. 停用应用记录 `DISABLED`。
5. 审计记录调用者用户 ID，缺失时记录 `unknown`。
6. 新增 `GET /admin-api/v1/tenants/{id}/applications/{applicationId}/audit`。
7. 管理后台应用表格新增「审计」操作，展示操作、操作人与时间。

## 2. 非目标

1. 不实现审计导出。
2. 不实现审计保留策略。
3. 不记录请求体与密钥。
4. 不实现跨应用全局审计查询。

## 3. 数据变化

    CREATE TABLE application_audit_logs (
        id uuid PRIMARY KEY,
        tenant_id uuid NOT NULL,
        application_id uuid NOT NULL,
        action varchar(30) NOT NULL,
        actor varchar(100),
        detail varchar(300),
        created_at timestamptz NOT NULL
    );

    CREATE INDEX idx_application_audit_app
        ON application_audit_logs (application_id, created_at);

## 4. 接口

    GET /admin-api/v1/tenants/{tenantId}/applications/{applicationId}/audit

响应：

    [{"id":"...","applicationId":"...","action":"KEY_ROTATED",
      "actor":"...","detail":null,"createdAt":"..."}]

## 5. 新增或修改的文件

    backend/services/barezen-tenant-service/
    ├── src/main/resources/db/migration/V4__application_audit.sql
    ├── src/main/java/.../application/ApplicationAuditEntity.java
    ├── src/main/java/.../application/ApplicationAuditRepository.java
    ├── src/main/java/.../tenant/TenantService.java
    ├── src/main/java/.../web/ApplicationAuditView.java
    ├── src/main/java/.../web/InternalTenantController.java
    └── src/test/java/.../TenantApiTest.java

    frontend/
    ├── packages/shared-types/src/index.ts
    ├── packages/api-client/src/index.ts
    └── apps/admin-console/src/pages/TenantsPage.vue

## 6. 处理流程

1. 管理端调用创建、轮换或停用。
2. 网关把登录用户 ID 写入 `X-BareZen-User-Id`。
3. 租户服务在业务事务内写入审计记录。
4. 审计查询按应用过滤，按时间倒序。
5. 管理端展示操作、操作人与时间。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-tenant-service -am test

    cd frontend
    pnpm --filter @barezen/admin-console build

## 8. 预期输出

租户模块接口测试 12 个通过，包含审计动作断言；
全量 `./mvnw verify` 为 BUILD SUCCESS；管理后台构建通过。

## 9. 手工验证

1. 创建应用，查看审计出现 `CREATED`。
2. 轮换密钥，出现 `KEY_ROTATED`。
3. 停用应用，出现 `DISABLED`。
4. 管理后台点击「审计」可以看到三条记录与操作人。

## 10. 设计取舍

1. 审计与业务同事务写入，避免操作成功但审计丢失。
2. 只记录动作、操作人与时间，不记录 Key 或请求体。
3. 应用内查询，暂不提供全局审计。
4. 操作人来自网关内部头，缺失时兜底 unknown。

## 11. 已知限制

1. 没有审计导出与保留策略。
2. 没有全局审计检索。
3. 开发环境认证关闭时操作人多为 unknown。
4. 审计表会随操作增长，未做归档。

## 12. 对应提交

    feat: 记录应用操作审计
    6a6afc8

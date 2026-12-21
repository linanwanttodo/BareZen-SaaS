# 第 163 步：RBAC 迁移改为可移植写法并同步测试

全量 `verify` 暴露两处问题：

1. V8 使用 PostgreSQL 专有 `ON CONFLICT (...)`，H2 迁移测试无法执行；
2. 迁移测试与 Testcontainers IT 的脚本计数仍是旧值；仪表盘金额缺少币种标注。

## 1. 修复

1. V8 改为逐条 `INSERT ... SELECT ... WHERE NOT EXISTS`，与 V6 风格一致，
   PostgreSQL 与 H2 都能执行；角色权限绑定同样用 NOT EXISTS 幂等；
2. 迁移测试：忘记版本扩展为 6/7/8，期望应用 3 个脚本；
   Testcontainers IT 计数更新为 5（生产路径）与 8（含种子）；
3. 仪表盘「已收金额」标注（CNY），避免多币种误读。

## 2. 验证

    ./mvnw -o -B verify

全量 BUILD SUCCESS；identity 36 个测试（含 H2 迁移与 Testcontainers IT）全绿；
前端 typecheck/单测/构建通过。

## 3. 文件

    backend/services/barezen-identity-service/src/main/resources/db/migration/V8__rbac_production_seed.sql
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/PlatformAdminBootstrapMigrationTest.java
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/IdentityMigrationPostgresIT.java
    frontend/apps/admin-console/src/pages/DashboardPage.vue

## 4. 对应提交

- fix: RBAC 迁移改为可移植写法并同步测试
- docs: 补充迁移可移植性教程

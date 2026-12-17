# 第 146 步：生产库自举全部 RBAC 权限

上线审计 P0-6：V6 只自举 PLATFORM_ADMIN 与一个权限点，其余业务权限只在
开发种子；全新生产库即使建了管理员，管理台也全部 403。

## 1. 迁移

新增 `V8__rbac_production_seed.sql`：

1. `ADMIN` 角色按 code 幂等创建；
2. 21 个业务权限点按 code 幂等插入（含 PLATFORM.SYSTEM.READ）；
3. ADMIN 与全部权限绑定，重复执行无副作用；
4. 不创建任何用户账号：首个管理员仍由运维手工创建后授予 ADMIN/PLATFORM_ADMIN。

## 2. 验证

在现有 dev 库执行迁移：三条语句均为 `INSERT 0 0`（幂等无重复）；
权限总数 21，ADMIN 绑定 21 条。生产空库由 Flyway 启动时自动执行。

## 3. 文件

    backend/services/barezen-identity-service/src/main/resources/db/migration/V8__rbac_production_seed.sql

## 4. 对应提交

- fix: 生产库自举全部 RBAC 权限
- docs: 补充生产 RBAC 自举教程

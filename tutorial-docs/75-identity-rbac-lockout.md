# 第 75 步：权限点、角色权限与登录锁定

本步补齐 docs/SECURITY.md 与设计文档中明确的身份服务缺口：

1. 权限点与角色权限（RBAC 数据模型与维护接口）。
2. 登录记录审计。
3. 登录失败锁定。

## 1. 数据模型

新增迁移 `V3__identity_rbac.sql`：

    CREATE TABLE permissions (
        id uuid PRIMARY KEY,
        code varchar(100) NOT NULL UNIQUE,
        name varchar(100) NOT NULL,
        created_at timestamptz NOT NULL
    );

    CREATE TABLE role_permissions (
        role_id uuid NOT NULL REFERENCES roles (id),
        permission_id uuid NOT NULL REFERENCES permissions (id),
        PRIMARY KEY (role_id, permission_id)
    );

    CREATE TABLE login_records (
        id uuid PRIMARY KEY,
        user_id uuid REFERENCES users (id),
        email varchar(320) NOT NULL,
        success boolean NOT NULL,
        failure_reason varchar(50),
        ip_address varchar(64),
        user_agent varchar(300),
        created_at timestamptz NOT NULL
    );

    CREATE INDEX idx_login_records_email_created ON login_records (email, created_at DESC);
    CREATE INDEX idx_login_records_user_created  ON login_records (user_id, created_at DESC);

设计约定：

1. 权限点编码全大写点分，例如 `PAYMENT.REFUND`、`IDENTITY.RBAC.WRITE`。
2. `role_permissions` 整体替换，不做增量增删，避免残留失效授权。
3. `login_records.user_id` 允许为空：邮箱不存在或锁定时的尝试没有对应用户。
4. 锁定判定按邮箱计数，未注册邮箱同样计数，防止用户名枚举。

## 2. RBAC 业务

`RbacService` 提供：

1. `createPermission`：创建权限点，重复编码 409。
2. `listPermissions`：按编码排序列出全部权限点。
3. `assignPermissions(roleCode, codes)`：整体替换角色权限，
   角色不存在 404，权限编码不存在 400。
4. `findRolePermissions(roleCode)`：查询角色当前权限集合。
5. `permissionsOfRoles(roleCodes)`：汇总一组角色的权限，供网关后续做强制校验使用。

内部接口：

    POST   /internal-api/v1/identity/permissions
    GET    /internal-api/v1/identity/permissions
    GET    /internal-api/v1/identity/roles/{code}/permissions
    POST   /internal-api/v1/identity/roles/{code}/permissions
    GET    /internal-api/v1/identity/users/{id}/login-records

这些接口仍在 `/internal-api` 下，只允许内网访问，不进入网关路由表。

## 3. 登录记录与锁定

`LoginGuardService`：

1. 每次登录尝试都通过 `REQUIRES_NEW` 独立事务写入 `login_records`，
   主事务回滚不影响审计记录。
2. 失败原因枚举：`BAD_CREDENTIALS`、`LOCKED`、`DISABLED`。
3. 登录前检查：同一邮箱在窗口内失败次数达到上限即锁定，
   锁定期间即使密码正确也返回 401，文案为「登录尝试过多，请稍后再试」，
   与密码错误文案区分，方便合法用户理解等待。
4. 默认阈值：10 分钟窗口内 5 次失败锁定 15 分钟，可配置：

       barezen.identity.login-guard.max-failures: 5
       barezen.identity.login-guard.window-seconds: 600
       barezen.identity.login-guard.lock-seconds: 900

`UserService.login` 在每个分支记录尝试：

1. 未注册邮箱：匹配一次哑哈希保持恒定耗时，然后记录 `BAD_CREDENTIALS`。
2. 密码错误：记录 `BAD_CREDENTIALS`。
3. 账号禁用：记录 `DISABLED`。
4. 成功：记录成功。
5. 锁定命中：记录 `LOCKED` 后抛出异常。

## 4. 种子数据

dev 种子新增 `V4__rbac_seed.sql`：

1. 20 个常用权限点（租户、目录、订阅、支付、账单、用量、权益、Webhook、通知、平台状态、身份管理）。
2. `ADMIN` 角色绑定全部权限点。
3. 生产配置不加载 `db/seed`，生产环境由管理员用内部接口自行创建。

## 5. 新增或修改的文件

    backend/services/barezen-identity-service/
    ├── src/main/resources/db/migration/V3__identity_rbac.sql
    ├── src/main/resources/db/seed/V4__rbac_seed.sql
    ├── src/main/java/.../rbac/PermissionEntity.java
    ├── src/main/java/.../rbac/PermissionRepository.java
    ├── src/main/java/.../rbac/RolePermissionEntity.java
    ├── src/main/java/.../rbac/RolePermissionRepository.java
    ├── src/main/java/.../rbac/LoginRecordEntity.java
    ├── src/main/java/.../rbac/LoginRecordRepository.java
    ├── src/main/java/.../rbac/RbacService.java
    ├── src/main/java/.../rbac/LoginGuardService.java
    ├── src/main/java/.../rbac/PermissionView.java
    ├── src/main/java/.../rbac/CreatePermissionRequest.java
    ├── src/main/java/.../rbac/RolePermissionView.java
    ├── src/main/java/.../user/UserService.java
    ├── src/main/java/.../web/InternalIdentityController.java
    └── src/test/java/.../IdentityApiTest.java

    docs/SECURITY.md
    docs/API.md

## 6. 测试

新增两个接口测试：

1. `createsPermissionAndAssignsItToRole`：
   创建角色与权限点、重复编码 409、整体替换、查询回读、未知权限 400、未知角色 404。
2. `recordsLoginAttemptsAndLocksAfterRepeatedFailures`：
   成功登录后用户记录为 1 条；连续 5 次密码错误；第 7 次携带正确密码被锁定 401；
   锁定尝试按邮箱记录（userId 为空），用户名下记录保持 6 条。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-identity-service -am test

## 8. 预期输出

身份模块 20 个测试通过，0 失败、0 错误。

    tests=20
    failures=0
    errors=0

## 9. 手工验证

1. dev 启动 identity 服务，Flyway 执行 V3、V4。
2. `GET /internal-api/v1/identity/roles/ADMIN/permissions` 返回 20 个权限编码。
3. 用错误密码连续登录 5 次，第 6 次用正确密码返回
   「登录尝试过多，请稍后再试」。
4. 15 分钟后（或调小 lock-seconds 重启）同一账号可正常登录。
5. `GET /internal-api/v1/identity/users/{id}/login-records` 可看到全部尝试。

## 10. 设计取舍

1. 权限点先落库与维护，不在网关强制校验。强制校验需要网关查询权限集合或 JWT 携带权限，
   属于下一步工作，避免一步改动两个服务的安全边界。
2. 锁定按邮箱而不是 IP：单 IP 后多账号爆破与单账号多 IP 都覆盖前者；
   IP 维度限流留待网关统一实现。
3. 锁定文案与密码错误不同。锁定是暂时状态，如实提示能减少客服成本；
   账号是否存在仍然不可枚举（未注册邮箱走同一条失败路径）。
4. 登录记录保留原始邮箱小写形式，`user_id` 为空表示无法关联注册用户。
5. 整体替换角色权限而不是增量修改，权限回收不依赖调用方记得删除。

## 11. 对应提交

    9b36789 feat: 身份服务权限点与登录锁定
    a80f341 fix: 角色权限关联表补充主键列

补充说明：首次提交的 V3 迁移把 `role_permissions` 定义为
`PRIMARY KEY (role_id, permission_id)`，实体却使用代理主键 `id`，
容器部署时 JPA 插入报「column id does not exist」。a80f341 把表改为
`id uuid PRIMARY KEY` 加 `UNIQUE (role_id, permission_id)`，与实体一致。
已有本地环境需要删除 `identity_db` 重建（Flyway 会重新执行全部迁移与种子）：

    docker compose --profile infra --profile backend \
      -f infrastructure/docker-compose.yml --env-file infrastructure/.env stop identity-service
    docker exec barezen-postgres psql -U postgres \
      -c "drop database identity_db with (force)" \
      -c "create database identity_db owner identity_user"
    docker compose --profile infra --profile backend \
      -f infrastructure/docker-compose.yml --env-file infrastructure/.env up -d identity-service

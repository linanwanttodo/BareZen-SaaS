# 第 35 步：刷新令牌与角色分配

本步补齐认证生命周期：访问令牌短期有效，刷新令牌负责续期与撤销；
同时开放角色创建与分配，让新建用户不再只能依赖种子账号获得权限。

## 1. 本步目标

1. 登录同时返回访问令牌与刷新令牌；刷新令牌为 32 字节随机值，数据库只保存 SHA-256 哈希。
2. 刷新时轮换令牌：旧令牌立即失效，重复使用返回 401。
3. 登出撤销刷新令牌，令牌不存在或已撤销同样返回成功，便于安全重试。
4. 提供内部角色创建与用户角色替换接口，角色编码大小写归一。
5. 管理后台在访问令牌临近过期时自动刷新，并在路由切换后同步登录状态。

## 2. 非目标

1. 不实现多设备会话管理界面。
2. 不实现权限点级别的细粒度授权，当前只区分角色编码。
3. 不实现密码修改与找回。

## 3. 前置条件

1. 已完成第 34 步。
2. `identity_db` 的 `refresh_tokens` 表已由 V1 迁移创建。

## 4. 新增或修改的文件

    backend/services/barezen-identity-service/
    ├── src/main/java/.../auth/RefreshTokenEntity.java
    ├── src/main/java/.../auth/RefreshTokenRepository.java
    ├── src/main/java/.../auth/RefreshTokenService.java
    ├── src/main/java/.../auth/IssuedRefreshToken.java
    ├── src/main/java/.../user/RoleRepository.java
    ├── src/main/java/.../user/UserService.java            登录、刷新、登出、角色
    ├── src/main/java/.../web/AssignRolesRequest.java
    ├── src/main/java/.../web/CreateRoleRequest.java
    ├── src/main/java/.../web/RoleView.java
    ├── src/main/java/.../web/AuthController.java          新增 refresh 与 logout
    ├── src/main/java/.../web/InternalIdentityController.java
    ├── src/main/java/.../web/TokenResponse.java
    ├── src/main/java/.../config/JwtProperties.java        刷新令牌有效期
    └── src/main/resources/application.yml

    backend/gateway/barezen-gateway/
    ├── src/main/resources/application.yml                 刷新与登出公开路由
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../route/GatewayRouteConfigurationTest.java

    frontend/
    ├── packages/shared-types/src/index.ts                 LoginResponse 增加刷新字段
    ├── packages/api-client/src/index.ts                   refreshLogin、logoutSession
    └── apps/admin-console/src/auth.ts、src/App.vue        自动刷新与会话同步

## 5. 接口

### 登录

    POST /platform-api/v1/auth/login
    {"email":"admin@barezen.local","password":"见根目录 README"}

响应新增 `refreshToken` 与 `refreshExpiresIn`。

### 刷新

    POST /platform-api/v1/auth/refresh
    {"refreshToken":"<登录返回的刷新令牌>"}

成功返回新的访问令牌与刷新令牌；旧刷新令牌再次使用返回 401。

### 登出

    POST /platform-api/v1/auth/logout
    {"refreshToken":"<刷新令牌>"}

幂等，重复调用返回 200。

### 角色

内部接口，只在容器网络内可达：

    POST /internal-api/v1/identity/roles
    {"code":"OPS","name":"运维"}

    POST /internal-api/v1/identity/users/{userId}/roles
    {"roles":["OPS"]}

角色分配后，用户下次登录签发的访问令牌包含新角色。

## 6. 设计取舍

1. 刷新令牌轮换而不是延长原令牌，降低长期令牌泄露的影响面。
2. 不实现“检测到已撤销令牌就撤销全部会话”，避免误登出其他设备；已撤销令牌直接 401。
3. 刷新令牌不写入日志，响应只在签发时返回一次。
4. 管理后台每 30 秒检查一次，距离过期不足 2 分钟才刷新，避免无意义请求。
5. 前端只把令牌放在 `sessionStorage`，关闭标签页即失效。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-identity-service,backend/gateway/barezen-gateway -am test

    cd frontend
    pnpm --filter @barezen/admin-console build

## 8. 预期输出

Identity 模块 18 个测试通过：

    Tests run: 18, Failures: 0, Errors: 0, Skipped: 0

网关 22 个测试通过：

    Tests run: 22, Failures: 0, Errors: 0, Skipped: 0

手工验证：

1. 登录拿到 `refreshToken`。
2. 调用刷新接口拿到新令牌。
3. 用旧刷新令牌再次刷新返回 401。
4. 登出后刷新返回 401。
5. 分配角色后重新登录，`roles` 包含新角色。

## 9. 已知限制

1. 未实现刷新令牌的设备列表与主动踢出。
2. 角色只用于网关传递与状态接口判定，业务接口尚未按角色细分权限。
3. 种子管理员仍只在 dev profile 加载，生产需要先创建管理员并分配 `ADMIN` 角色。

## 对应提交

    feat: 实现刷新令牌与角色分配
    0d0add2

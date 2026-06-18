# 第 24 步：身份注册登录与 JWT

本步实现第一个业务闭环：用户、角色、密码登录、JWT 签发与管理后台登录页。
登录令牌目前只签发，业务 API 鉴权在后续步骤接入。

## 1. 本步目标

1. identity_db 建立用户、角色、用户角色、刷新令牌四张表，由 Flyway 管理。
2. 实现创建用户、按 ID 或邮箱查询、内部认证与公开登录接口。
3. 密码使用 BCrypt 保存，响应与日志不出现密码或哈希。
4. 使用 JDK 实现 HMAC-SHA256 JWT，不引入第三方 JWT 库。
5. 网关增加显式登录路由，管理后台增加登录页并保存会话。
6. 开发环境提供固定演示账号，生产配置不加载种子目录。

## 2. 非目标

1. 不实现刷新令牌、注销、找回密码。
2. 不实现角色分配接口与 RBAC 鉴权。
3. 网关暂不校验令牌，受保护 API 在后续步骤接入。
4. 不接入短信、邮件或第三方身份提供商。

## 3. 前置条件

1. 已完成第 00 至 23 步，全栈可启动。
2. JDK 21 与 pnpm 可用。
3. 本地数据库卷可以重建，或已手工修正数据库所有者。

## 4. 新增或修改的文件

    backend/services/barezen-identity-service/
    ├── pom.xml                                       增加 JPA、BCrypt、Flyway 自动配置
    ├── src/main/java/.../auth/                        JwtService、JwtClaims、IssuedToken
    ├── src/main/java/.../config/                      JwtProperties、IdentityConfiguration
    ├── src/main/java/.../user/                        实体、仓库、状态与业务服务
    ├── src/main/java/.../web/                         登录、内部用户、请求与响应模型
    ├── src/main/resources/db/migration/V1__identity_schema.sql
    ├── src/main/resources/db/seed/V2__identity_seed.sql
    ├── src/main/resources/application.yml             数据源、Flyway、JPA
    └── src/test/java/.../IdentityApiTest.java         真实端口接口测试

    backend/gateway/barezen-gateway/src/main/resources/application.yml        登录显式路由
    backend/gateway/barezen-gateway/src/main/resources/application-prod.yml   生产保留登录路由
    infrastructure/docker-compose.yml                                         网关注入身份服务地址
    frontend/packages/shared-types/src/index.ts                               登录类型
    frontend/packages/shared-utils/src/index.ts                               支持 POST 与错误解析
    frontend/packages/api-client/src/index.ts                                 login 方法
    frontend/apps/admin-console/src/pages/LoginPage.vue                       登录页
    frontend/apps/admin-console/src/auth.ts                                  会话存储
    frontend/tests/e2e/admin-console.spec.ts                                  登录页冒烟

## 5. 执行命令

### 5.1 数据库迁移

V1 创建四张表，V2 只在开发环境加载：

    roles(id, code, name)
    users(id, email, password_hash, display_name, status, created_at, updated_at)
    user_roles(user_id, role_id)
    refresh_tokens(id, user_id, token_hash, expires_at, revoked_at, created_at)

Flyway 在 Boot 4 中需要单独引入 spring-boot-flyway 自动配置模块，
只加 flyway-core 不会执行迁移。

初始化脚本把数据库所有者改为服务用户，否则 PostgreSQL 15 之后
服务用户没有 public schema 的建表权限，首次迁移会失败。

### 5.2 接口

内部接口：

    POST /internal-api/v1/identity/users
    GET  /internal-api/v1/identity/users/{id}
    GET  /internal-api/v1/identity/users?email=...
    POST /internal-api/v1/identity/authenticate

公开接口：

    POST /platform-api/v1/auth/login

> 第 101 步删除了 `POST /internal-api/v1/identity/authenticate`：
> 它是公开登录的冗余副本且没有任何权限点，容器网络内可无鉴权登录任意账号。

登录成功返回：

    {"data":{"accessToken":"...","tokenType":"Bearer","expiresIn":900,
             "userId":"...","displayName":"开发管理员","roles":["ADMIN"]},"error":null}

邮箱不存在与密码错误统一返回 COMMON_UNAUTHORIZED，不区分原因。

### 5.3 网关路由

登录路由使用显式静态目标，不使用服务发现动态代理：

    - id: identity-auth-login
      uri: ${BAREZEN_IDENTITY_URI:http://127.0.0.1:8081}
      predicates:
        - Path=/platform-api/v1/auth/login

Compose 注入 BAREZEN_IDENTITY_URI=http://identity-service:8080。
生产 profile 会整体覆盖 routes，因此登录路由必须在生产配置中再声明一次。

### 5.4 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-identity-service -am test
    ./mvnw verify
    bash scripts/up.sh

登录验证：

    curl -s -X POST http://127.0.0.1:8080/platform-api/v1/auth/login \
      -H 'Content-Type: application/json' \
      -d '{"email":"admin@barezen.local","password":"见根目录 README"}'

## 6. 预期输出

Identity 模块 14 个测试通过：

    Tests run: 14, Failures: 0, Errors: 0, Skipped: 0

全量构建：

    BUILD SUCCESS

登录返回 accessToken，管理后台登录页可跳转到仪表盘。
数据库中出现 flyway_schema_history 与四张业务表，所有者为 identity_user。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d identity_db -c '\dt'
    curl -s -o /dev/null -w '%{http_code}\n' -X DELETE \
      http://127.0.0.1:8080/platform-api/v1/system/services
    curl -s -o /dev/null -w '%{http_code}\n' -X POST \
      http://127.0.0.1:8080/platform-api/v1/auth/login \
      -H 'Content-Type: text/plain' -d x

预期：表存在；错误方法返回 405；错误内容类型返回 415。

## 8. 常见问题

**迁移没有执行，接口报 relation users does not exist。**
Boot 4 需要 spring-boot-flyway 模块。只依赖 flyway-core 时不会注册迁移自动配置。

**迁移报 permission denied for schema public。**
数据库所有者仍是 postgres。初始化脚本已改为 ALTER DATABASE ... OWNER TO ...；
已有数据卷需要手工执行一次。

**网关启动报 Unsupported config data location nacos。**
保留 nacos 配置导入时必须有对应配置客户端；本步网关未新增远端配置依赖，
部署时确认镜像内已包含 Nacos 配置解析器。

**生产环境登录 404。**
profile 配置中的 routes 是整体覆盖，生产配置要重复声明登录路由。

**种子账号登录失败。**
种子只在 dev 加载，且哈希对应根目录 README 中记录的开发口令；
生产配置排除了 db/seed。

## 9. 提交说明

    提交说明：feat: 实现身份注册登录与 JWT
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现身份注册登录与 JWT
    f5181eb

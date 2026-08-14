# 第 115 步：管理台用户页与运维加固

第 114 步之后，管理台仍缺用户与角色入口；同时上线体检遗留三项运维问题：
定时任务单实例设计、镜像以 root 运行、CI 缺少依赖与密钥扫描。本步逐项关闭。

## 1. 用户与角色管理

1. 身份服务增加 `GET /internal-api/v1/identity/users/all`（分页用户）与
   `GET /internal-api/v1/identity/roles`（全部角色）。
2. 网关增加 `identity-admin` 路由，把 `/admin-api/v1/identity/**` 重写到
   身份服务内部路径；权限点沿用 `IDENTITY.USER.WRITE` 与 `IDENTITY.RBAC.WRITE`。
3. 管理台新增「用户」页：用户列表、创建用户、角色多选保存、最近登录记录。
4. `api-client` 与 `shared-types` 增加用户、角色、权限与登录记录类型和接口。

## 2. 定时任务认领锁

1. `barezen-common-web` 增加 `DatabaseTaskLock`：按任务名在
   `scheduler_locks` 表认领，租约 5 分钟，过期可被其他实例接管；锁表首次
   使用时创建。
2. 有数据源的服务自动注册锁实例；网关无数据源不注册。
3. 订阅续期、支付意图过期、退款重试、Webhook 重试与通知回收五个调度器
   都改为先认领后执行，结束释放锁。
4. 锁表不可用时按未抢到处理，宁可跳过一轮也不重复执行。

## 3. 镜像与 CI 加固

1. 全部服务镜像改为非 root 用户（uid 10001）运行，增加
   `-XX:MaxRAMPercentage=75` 与 `-XX:+ExitOnOutOfMemoryError`。
2. 每个服务构建上下文增加 `.dockerignore`，排除 `target/`。
3. CI 增加依赖漏洞扫描、gitleaks 敏感信息扫描，并新增独立 job 扫描提交历史。

## 4. 仓库规范

1. 新增 `LICENSE`（MIT）、`CONTRIBUTING.md`、`CHANGELOG.md`。
2. README 技术栈表纠正为实际使用的前端技术，删除未使用的组件库表述。
3. 删除 dev profile 内置 JWT 签名密钥，本地启动同样从 `.env` 注入；
   身份服务测试显式提供测试密钥。

## 5. 文件

    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/user/RoleRepository.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/user/UserRepository.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/user/UserService.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/web/InternalIdentityController.java
    backend/services/barezen-identity-service/src/main/resources/application-dev.yml
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/IdentityApiTest.java
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/IdentityServiceApplicationTest.java
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/PlatformAdminBootstrapMigrationTest.java
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/auth/RefreshTokenConcurrencyTest.java

    backend/gateway/barezen-gateway/src/main/resources/application.yml
    backend/gateway/barezen-gateway/src/main/resources/application-prod.yml
    backend/gateway/barezen-gateway/src/main/resources/application-dev.yml
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/route/GatewayRouteConfigurationTest.java

    backend/platform/barezen-common-web/pom.xml
    backend/platform/barezen-common-web/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/scheduling/DatabaseTaskLock.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/scheduling/TaskLockConfiguration.java

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/subscription/SubscriptionRenewalScheduler.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentIntentExpiryScheduler.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/RefundRetryScheduler.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/delivery/WebhookRetryScheduler.java
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/messaging/NotificationRecoveryScheduler.java

    backend/services/*/Dockerfile
    backend/gateway/*/Dockerfile
    backend/services/*/.dockerignore
    backend/gateway/*/.dockerignore
    .github/workflows/ci.yml

    frontend/packages/api-client/src/index.ts
    frontend/packages/shared-types/src/index.ts
    frontend/apps/admin-console/src/main.ts
    frontend/apps/admin-console/src/App.vue
    frontend/apps/admin-console/src/pages/UsersPage.vue

    LICENSE
    CONTRIBUTING.md
    CHANGELOG.md
    README.md
    docs/SECURITY.md

## 6. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/services/barezen-identity-service test
    ./mvnw -o -pl backend/services/barezen-payment-service test
    ./mvnw -o -pl backend/services/barezen-webhook-service,backend/services/barezen-notification-service test
    ./mvnw -o -pl backend/gateway/barezen-gateway test
    ./mvnw -o -B verify
    cd frontend && pnpm -r typecheck && pnpm -r test

结果：

    identity      35 个测试，0 失败
    payment       91 个测试，0 失败
    webhook       45 个测试，0 失败
    notification  42 个测试，0 失败
    gateway       84 个测试，0 失败
    全量 verify   BUILD SUCCESS
    前端          typecheck 与 37 个单元测试通过

## 7. 已知限制

1. 锁表由服务首次使用时创建，不走 Flyway；如需统一管理可改为迁移。
2. 镜像仍依赖构建机先产出 jar，未改为多阶段构建。
3. 依赖扫描与密钥扫描在 CI 中为 `continue-on-error`，先以报告形式接入，
   稳定后再改为阻断。
4. 用户页的角色权限点仍是全局的，未做租户级授权。

## 对应提交

| 提交 | 说明 |
|---|---|
| d4a89c4 | feat: 管理台增加用户与角色管理 |
| 8c3182d | docs: 补充许可证与贡献指南 |
| 8ab6e16 | fix: 开发环境 JWT 密钥改为外部注入 |
| df43586 | build: 镜像非 root 运行并补充 CI 扫描 |
| 3611b51 | build: 各服务构建上下文排除测试产物 |
| cfe4cea | feat: 定时任务增加数据库认领锁 |
| （本教程提交） | docs: 补充用户页与运维加固教程 |
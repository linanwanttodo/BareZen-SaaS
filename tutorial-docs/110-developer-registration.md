# 第 110 步：开发者注册与邮箱验证

第 109 步之前，用户只能由管理员通过内部接口创建，规格中的「开发者注册」主流程
没有入口。本步增加公开注册与邮箱验证：注册创建待验证用户，验证邮件由通知
服务发送，验证通过后才能登录。

## 1. 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/platform-api/v1/auth/register` | 公开注册，创建待验证用户并发送验证邮件 |
| POST | `/platform-api/v1/auth/verify-email` | 消费验证令牌并激活用户 |

两条路径为网关公开路由（`identity-auth-register`、`identity-auth-verify-email`），
不要求令牌。注册响应固定为「如果邮箱可用，验证邮件已发送」，不透露邮箱
是否已存在。

## 2. 验证令牌

1. `email_verification_tokens` 表（迁移 V7）只保存 SHA-256 哈希。
2. 令牌为 32 字节随机值，有效期 24 小时，一次性消费；消费用条件更新，
   并发验证只有一个成功。
3. 对同一待验证邮箱重复注册会作废旧令牌并生成新令牌，等价于重发验证邮件。
4. 注册不直接签发访问令牌；用户状态为 `PENDING_VERIFICATION`，登录与刷新
   一律按未认证处理。

## 3. 验证邮件

1. 通知服务增加生产迁移 V9：`identity-email-verification` 模板，
   正文使用 `{{displayName}}` 与 `{{verifyUrl}}` 占位符。
2. 身份服务在注册事务提交后调用通知服务内部接口创建并发送消息；
   发送失败只记录日志，不阻断注册，重新注册即可重发。
3. 验证链接前缀由 `BAREZEN_IDENTITY_VERIFICATION_BASE_URL` 配置，默认指向
   开发者门户的 `/verify-email` 页面；该页面在前端步骤实现。

## 4. 文件

    backend/services/barezen-identity-service/src/main/resources/db/migration/V7__email_verification.sql
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/user/UserStatus.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/EmailVerificationTokenEntity.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/EmailVerificationTokenRepository.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/RegistrationService.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/VerificationMail.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/VerificationNotifier.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/NotificationVerificationNotifier.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/web/RegisterRequest.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/web/RegisterResponse.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/web/VerifyEmailRequest.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/web/AuthController.java
    backend/services/barezen-identity-service/src/main/resources/application.yml
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/IdentityApiTest.java
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/PlatformAdminBootstrapMigrationTest.java
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/IdentityMigrationPostgresIT.java

    backend/services/barezen-notification-service/src/main/resources/db/migration/V9__identity_verification_template.sql

    backend/gateway/barezen-gateway/src/main/resources/application.yml
    backend/gateway/barezen-gateway/src/main/resources/application-prod.yml
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/GatewayAuthFilter.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/route/GatewayRouteConfigurationTest.java

    infrastructure/docker-compose.yml
    infrastructure/docker-compose.prod.yml
    infrastructure/.env.example

## 5. 验证

受影响模块测试：

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/services/barezen-identity-service -am test
    ./mvnw -o -pl backend/gateway/barezen-gateway -am test

结果：

    identity  35 个测试，0 失败（新增注册、验证、重发与重复邮箱用例）
    gateway   84 个测试，0 失败（新增两条公开路由断言）

端到端验证（重新构建 identity-service、notification-service、gateway 镜像后）：

    POST /platform-api/v1/auth/register                200
    POST /platform-api/v1/auth/verify-email（正确令牌） 200
    POST /platform-api/v1/auth/login（验证后）          200
    POST /platform-api/v1/auth/verify-email（重放）     400

dev 环境的通知渠道是日志通道，邮件正文不落日志，验证令牌从
`notification_db.notification_messages.payload` 的 `verifyUrl` 中取出后调用
验证接口；生产环境配置 SMTP 后直接从邮件取链接。登录与刷新在验证前一律 401。

## 6. 已知限制

1. dev 通知渠道为日志通道，只记录模板与掩码收件人；真实邮件需要配置 SMTP。
2. 验证链接指向开发者门户 `/verify-email` 页面，该页面尚未实现，当前可通过
   接口直接验证；前端步骤补齐页面。
3. 过期令牌没有定时清理任务，靠唯一索引与查询条件保证正确性；数据量增长后
   需要增加清理调度。
4. 注册没有单独的 IP 限流，与登录锁定同一套按邮箱计数的保护范围有限。

## 对应提交

| 提交 | 说明 |
|---|---|
| 33ef9fb | feat: 开发者注册与邮箱验证 |
| （本教程提交） | docs: 补充开发者注册教程 |
# 第 204 步：Webhook 与通知接口补租户归属校验

安全说明残留：Webhook 与通知服务按 ID 操作的接口没有显式校验资源所属租户，
开启租户校验后非成员仍可按端点、投递或消息 ID 读取、轮换密钥、停用、重试与发送；
内容投递也缺少端点归属检查。

## 1. 改动

Webhook：

- `WebhookService` 新增 `findEndpoint`，返回含 `tenantId` 的脱敏端点视图。
- `InternalWebhookController` 注入 `ResourceTenantGuard`：创建端点与按租户列出端点
  校验请求租户；轮换密钥、停用、创建投递、按端点列出投递校验端点归属；
  查询投递、尝试记录、重试投递先加载投递，再按端点归属校验。
- 非成员返回 404，且不改变端点密钥、状态或投递记录。

通知：

- `InternalNotificationController` 注入 `ResourceTenantGuard`：创建消息与按租户
  列出消息校验请求租户；按 ID 查询与发送消息先加载消息视图并校验其租户。
- 模板为全局配置，保持原权限点控制。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-webhook-service test
    ./mvnw -o -B -pl backend/services/barezen-notification-service test

结果：Webhook 62 个测试、通知 54 个测试全部通过。新增 `WebhookTenantIsolationTest`
（4 个用例）覆盖非成员创建/列出/轮换/停用端点与创建/列出/查询/重试投递均返回 404
且状态不变、成员与管理员放行；新增 `NotificationTenantIsolationTest`（3 个用例）
覆盖非成员创建/列出/查询/发送消息均返回 404 且消息保持 PENDING、提供方未被调用，
成员与管理员放行。

## 3. 文件

    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/service/WebhookService.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/web/InternalWebhookController.java
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookTenantIsolationTest.java
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/web/InternalNotificationController.java
    backend/services/barezen-notification-service/src/test/java/com/barezen/saas/notification/NotificationTenantIsolationTest.java

## 4. 对应提交

- fix: Webhook 与通知接口补租户归属校验

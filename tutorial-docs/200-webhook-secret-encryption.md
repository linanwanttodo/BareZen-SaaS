# 第 200 步：Webhook 端点密钥静态加密

审计 A-061：Webhook 端点签名密钥在 `webhook_endpoints.secret` 仍以明文保存，
数据库备份或只读账号泄露即可伪造 webhook 签名。

## 1. 改动

- 新增 `WebhookSecretCipher`：使用配置项 `barezen.webhook.secret-encryption-key`
  （Base64 编码的 32 字节主密钥）做 AES-256-GCM 加密，随机 12 字节 IV，
  密文格式为 `enc:v1:<base64(iv || ciphertext+tag)>`。
- 非 dev 环境未配置主密钥或主密钥格式错误时启动失败；dev 环境留空保持明文兼容。
- 端点创建与密钥轮换写入密文；投递签名与端点掩码视图读取时解密；读取到无前缀的
  旧值按明文兼容。
- 新增 `WebhookSecretBackfill`，启动完成后把存量明文密钥逐条加密回填。
- 迁移 `V6__webhook_secret_encryption.sql` 把 `secret` 列从 `varchar(100)` 扩为
  `varchar(512)`，实体列长度同步调整。
- 生产 compose 与本地 compose 透传 `BAREZEN_WEBHOOK_SECRET_ENCRYPTION_KEY`，
  生产覆盖文件要求显式注入。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-webhook-service verify

结果：58 个单元测试与 1 个 PostgreSQL 迁移集成测试全部通过。新增
`WebhookSecretCipherTest` 覆盖往返加解密、随机 IV、旧明文兼容、篡改失败、
非 dev 缺密钥与非法密钥；`WebhookApiTest` 新增用例验证数据库保存密文、
投递仍使用明文签名密钥、存量明文被回填为密文；迁移测试断言迁移数为 6 且
`secret` 列长度不少于 512。

## 3. 文件

    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/endpoint/WebhookEndpointEntity.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/service/WebhookSecretCipher.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/service/WebhookSecretBackfill.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/service/WebhookService.java
    backend/services/barezen-webhook-service/src/main/resources/application.yml
    backend/services/barezen-webhook-service/src/main/resources/db/migration/V6__webhook_secret_encryption.sql
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookSecretCipherTest.java
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookApiTest.java
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookMigrationPostgresIT.java
    infrastructure/docker-compose.yml
    infrastructure/docker-compose.prod.yml
    infrastructure/.env.example

## 4. 对应提交

- feat: Webhook 端点密钥静态加密

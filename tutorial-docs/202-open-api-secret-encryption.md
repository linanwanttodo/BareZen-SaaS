# 第 202 步：开放 API 应用签名密钥静态加密

开放 API 的应用签名密钥此前明文保存在 `applications.api_secret`，数据库
备份或只读账号泄露即可伪造任意应用的开放 API 请求签名。

## 1. 改动

- 新增 `ApiSecretCipher`：使用配置项 `barezen.tenant.api-secret-encryption-key`
  （Base64 编码的 32 字节主密钥）做 AES-256-GCM 加密，随机 12 字节 IV，
  密文前缀 `enc:v1:`；非 dev 环境缺少或格式错误时启动失败，dev 留空保持明文兼容。
- 创建应用与轮换 Key 写入密文，创建/轮换响应仍只返回一次明文；
  网关验签内部接口读取时解密后返回；无前缀旧值按明文兼容。
- 新增 `ApiSecretBackfill`，启动完成后把存量明文密钥加密回填。
- 迁移 `V7__application_secret_encryption.sql` 把 `api_secret` 列从
  `varchar(64)` 扩为 `varchar(512)`，实体列长度同步调整。
- 本地 compose 透传 `BAREZEN_TENANT_API_SECRET_ENCRYPTION_KEY`，生产覆盖文件
  要求显式注入。
- 新增 `TenantMigrationPostgresIT`，在真实 PostgreSQL 上验证租户服务五个迁移脚本、
  `api_secret` 列长度与 API Key 哈希唯一索引。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-tenant-service verify

结果：43 个单元/接口测试与 1 个 PostgreSQL 迁移集成测试全部通过。新增
`ApiSecretCipherTest` 覆盖往返加解密、随机 IV、旧明文兼容、篡改失败、缺密钥与
非法密钥；`TenantApiTest` 新增用例验证数据库保存密文、新验签接口解密返回、
存量明文被回填为密文。

## 3. 文件

    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/application/ApiSecretCipher.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/application/ApiSecretBackfill.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/application/TenantApplicationEntity.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantService.java
    backend/services/barezen-tenant-service/src/main/resources/application.yml
    backend/services/barezen-tenant-service/src/main/resources/db/migration/V7__application_secret_encryption.sql
    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/ApiSecretCipherTest.java
    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/TenantApiTest.java
    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/TenantMigrationPostgresIT.java
    backend/services/barezen-tenant-service/pom.xml
    infrastructure/docker-compose.yml
    infrastructure/docker-compose.prod.yml
    infrastructure/.env.example

## 4. 对应提交

- feat: 开放 API 应用签名密钥静态加密

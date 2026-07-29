# 第 108 步：开放 API 请求签名

第 107 步之前，开放 API 只校验应用 API Key。Key 一旦泄露，任何持有者都可以
重放读接口；后续要开放写接口（客户、结账、用量），仅靠 Key 不足以证明请求
来自应用本身。本步为应用增加 HMAC 签名密钥，网关校验请求签名；旧应用没有
密钥时保持原有 Key 认证，轮换密钥后自动要求签名。

## 1. 密钥生命周期

1. `applications` 表增加 `api_secret`（迁移 V6）。旧应用为空，继续只按 Key 认证。
2. 创建应用与轮换 Key 时生成 32 字节随机密钥，格式为 `bz_sk_` 加 base64url，
   只在本次响应中返回一次；列表、详情、停用接口返回 `null`。
3. 内部校验接口 `GET /internal-api/v1/tenants/applications/verify` 返回密钥原文，
   供网关验签；该接口只在容器网络内可达，并受内部令牌与权限点保护。
4. 密钥需要参与 HMAC，因此按原文保存（与 Webhook 签名密钥相同）。生产环境
   应通过数据库访问控制与备份加密保护该列，后续可迁移到 KMS。

## 2. 网关验签

开放 API 请求必须携带三个头（新应用）：

    X-BareZen-Timestamp: 1796634949
    X-BareZen-Nonce: nonce123456789
    X-BareZen-Signature: <64 位小写十六进制>

签名串固定为五行，使用 `\n` 分隔：

    METHOD
    PATH（含原始查询串）
    TIMESTAMP
    NONCE
    SHA256(BODY) 的十六进制

签名值：

    hex(HMAC-SHA-256(api_secret, 签名串))

校验规则：

1. 时间戳为 Unix 秒，只接受前后 300 秒内的值。
2. Nonce 为 8 到 64 位字母、数字、下划线或连字符；同一应用在 600 秒内
   只能使用一次。
3. 请求体上限 1 MB；空请求体使用空串的 SHA-256。
4. 签名比较使用常量时间比较；签名缺失、格式错误、时间戳过期、Nonce
   重放、摘要不匹配都返回 401。
5. 校验通过后移除三个签名头，再写入门禁写入的租户与应用头，避免下游看到
   签名材料。
6. 没有签名密钥的旧应用仍按 API Key 认证；轮换 Key 会同时生成新密钥，
   此后该应用必须签名。

Nonce 去重是单实例内存实现，与限流器一致；多网关实例部署时需要共享存储。
当前 compose 与部署文档都只运行一个网关实例。

## 3. 文件

后端：

    backend/services/barezen-tenant-service/src/main/resources/db/migration/V6__application_api_secret.sql
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/application/TenantApplicationEntity.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantService.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/web/ApplicationView.java
    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/TenantApiTest.java

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/OpenApiSignatureVerifier.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/ApiKeyVerifier.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/TenantApiKeyVerifier.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/GatewayAuthFilter.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/OpenApiSignatureVerifierTest.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/GatewayAuthFilterTest.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/TenantApiKeyVerifierTest.java

文档：

    docs/SECURITY.md
    docs/API.md

## 4. 验证

受影响模块测试：

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/services/barezen-tenant-service -am test
    ./mvnw -o -pl backend/gateway/barezen-gateway -am test

结果：

    tenant-service  33 个测试，0 失败
    gateway         84 个测试，0 失败（新增 8 个签名用例）

端到端验证（重新构建 tenant-service 与 gateway 镜像后）：

    GET /open-api/v1/me，仅 API Key                     401
    GET /open-api/v1/me，正确签名                       200
    同一 Nonce 重放                                     401
    对 /open-api/v1/me 签名但请求 /open-api/v1/me?x=1   401

签名脚本要点：签名串必须用真实换行拼接，`openssl dgst -hex` 输出要去掉
`SHA2-256(stdin)= ` 前缀，只保留 64 位十六进制。验证时创建的应用最后已停用。

## 5. 已知限制

1. Nonce 去重只在单个网关实例内有效；多实例部署前需要改为共享存储。
2. 密钥明文保存在 `applications.api_secret`，生产需要数据库访问控制与备份加密。
3. 请求体签名上限 1 MB；大批量用量上报需要拆分为多条请求。
4. 旧应用未轮换 Key 前仍可只凭 Key 访问读接口；上线后应要求全部应用轮换一次。
5. API 文档站目前只收录平台端点，开放 API 签名说明先写在 `docs/API.md`。

## 对应提交

| 提交 | 说明 |
|---|---|
| 76c3c3d | feat: 应用密钥增加 HMAC 签名密钥 |
| 15110f2 | feat: 网关校验开放 API 请求签名 |
| （本教程提交） | docs: 补充开放 API 签名教程 |
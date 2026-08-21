# 第 124 步：网关共享限流与 nonce 去重

上线体检记录：开放 API 限流与 nonce 去重是网关单实例内存实现。多实例部署时
各实例独立计数，限流配额按实例数放大，重放防护也只覆盖收到请求的那个实例。
本步把两项状态迁到 Redis 共享存储，并保留内存回退。

## 1. 存储抽象

新增两个接口与三对实现：

1. `RateLimitStore.tryAcquire(bucket, limit, windowMillis)`：
   - `InMemoryRateLimitStore`：原滑动窗口实现原样搬移；
   - `RedisRateLimitStore`：固定窗口 `INCR`，首键设置过期，`count <= limit` 放行。
2. `NonceStore.reserve(key, ttlSeconds)`：
   - `InMemoryNonceStore`：原内存实现原样搬移；
   - `RedisNonceStore`：`SET NX EX`，占用成功才放行。
3. 两个 Redis 实现失败时按放行处理并记录 WARN，避免 Redis 故障放大为
   开放 API 整体不可用；nonce 的 TTL 保持 600 秒，窗口 60 秒。

## 2. 装配

`SharedStoreConfiguration` 按 `barezen.redis.url` 装配：

1. URL 非空时创建 `LettuceConnectionFactory` 与 `ReactiveStringRedisTemplate`，
   两个 store 使用 Redis 实现；URL 解析支持 userinfo 形式的访问密码与库号。
2. URL 留空（dev 默认）时退回内存实现，不创建连接工厂，也不增加健康检查项。
3. `OpenApiSignatureVerifier` 与 `ApiKeyRateLimiter` 改为注入 store；
   保留原构造器供单元测试使用内存实现。
4. 键空间：`barezen:openapi:nonce:{应用ID}:{nonce}` 与
   `barezen:openapi:limit:{ip:|key:}{桶}`；Key 分桶仍用 SHA-256，不存明文 Key。
5. 内存实现的滑动窗口与 Redis 的固定窗口语义不同：Redis 模式下窗口边界处
   短时间最多可放行两倍配额，属于固定窗口限流的已知特性。

## 3. 部署

1. compose 新增 `redis` 服务（`redis:7-alpine`，AOF 开启，健康检查 `PING`），
   数据卷 `barezen-redis-data`；不发布宿主端口，避免与本机其他 Redis 冲突。
2. 网关注入 `BAREZEN_REDIS_URL: redis://redis:6379` 并依赖 redis 健康后启动。
3. 生产覆盖文件要求 `BAREZEN_REDIS_PASSWORD`，Redis 以 `--requirepass` 启动，
   网关 URL 携带 `redis://:<访问密码>@redis:6379` 形式凭据。
4. `.env.example` 增加 Redis 密码样例；`docs/SECURITY.md` 与
   `docs/DEPLOYMENT.md` 更新多实例说明。

## 4. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/RateLimitStore.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/InMemoryRateLimitStore.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/RedisRateLimitStore.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/NonceStore.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/InMemoryNonceStore.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/RedisNonceStore.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/SharedStoreConfiguration.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/OpenApiSignatureVerifier.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/ApiKeyRateLimiter.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/GatewayAuthFilter.java
    backend/gateway/barezen-gateway/src/main/resources/application.yml
    backend/gateway/barezen-gateway/pom.xml

    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/ApiKeyRateLimiterTest.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/SharedStoreConfigurationTest.java

    infrastructure/docker-compose.yml
    infrastructure/docker-compose.prod.yml
    infrastructure/.env.example
    docs/SECURITY.md
    docs/DEPLOYMENT.md

## 5. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/gateway/barezen-gateway -am test

结果：

    barezen-gateway  90 个测试，0 失败（新增 2 个 URL 解析用例，限流用例改断言 Mono）
    BUILD SUCCESS

容器验证（dev compose，Redis 与网关同网络）：

1. 限流：用占位 Key 连续请求开放 API 125 次，第 121 次起返回 429（共 5 次）；
   Redis 出现 `barezen:openapi:limit:key:{SHA-256}` 与 `barezen:openapi:limit:ip:{地址}`，
   超过 60 秒后过期（TTL -2）。
2. nonce：轮换测试应用密钥后发起签名请求——首次 200，同 nonce 重放 401，
   换新 nonce 再发返回 409（业务幂等，客户已存在）；
   Redis 出现 `barezen:openapi:nonce:{应用ID}:{nonce}`，TTL 约 600 秒。
3. 网关 `/actuator/health` 保持 UP；Redis 未配置时（本地单机）行为与之前一致。

## 6. 对应提交

1. `feat: 网关限流与 nonce 去重接入 Redis`
2. `docs: 补充共享限流教程`

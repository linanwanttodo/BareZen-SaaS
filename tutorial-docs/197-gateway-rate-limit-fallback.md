# 第 197 步：Redis 限流故障退回内存限流

审计 A-047 残留：nonce 去重已退回内存去重，但 `RedisRateLimitStore` 在 Redis
异常时仍直接返回放行，Redis 故障期间 API Key 配额完全失效。

## 1. 改动

`RedisRateLimitStore` 注入单实例 `InMemoryRateLimitStore` 作为降级实现：
Redis 脚本执行异常时记录告警并调用内存滑动窗口限流，超过配额同样拒绝。
`RedisSharedStoreIT` 的故障降级用例改为断言同一 bucket 第二次超限请求被拒绝。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/gateway/barezen-gateway verify

结果：网关单元测试与 4 个 Testcontainers Redis 集成测试全部通过。

## 3. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/RedisRateLimitStore.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/RedisSharedStoreIT.java

## 4. 对应提交

- fix: Redis 限流故障时退回内存限流

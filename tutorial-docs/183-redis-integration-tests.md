# 第 183 步：网关 Redis 共享存储补真实集成测试

审计 A-059：`RedisNonceStore` 与 `RedisRateLimitStore` 只有 Mockito 桩测试，
真实 Redis 上的 `SET NX EX`、Lua `INCR+EXPIRE`、并发抢占与故障降级都没有覆盖。

## 1. 真实测试暴露的缺陷

新增真实 Redis 测试后，限流用例失败：`RedisRateLimitStore` 把 `Long` 类型的
窗口秒数直接放进 `ReactiveStringRedisTemplate.execute` 的参数列表。模板使用
字符串序列化器，序列化 `Long` 时抛出异常，被 `onErrorResume` 吞掉后按放行处理。
也就是说生产环境的 Redis 限流脚本从未真正执行，所有请求都会被放行。
改为传入 `String.valueOf(seconds)` 后脚本正常执行。

另外，Spring Boot 重打包后的 jar 不能直接作为集成测试类路径（类在 `BOOT-INF` 下），
此前没有引用主代码的迁移 IT 没有暴露这个问题；本次在父 POM 为
`maven-failsafe-plugin` 显式配置
`classesDirectory=${project.build.outputDirectory}`。

## 2. 测试

1. 网关 `pom.xml` 增加 Testcontainers `testcontainers-junit-jupiter` 测试依赖。
2. 新增 `RedisSharedStoreIT`（`redis:7-alpine` 容器，无 Docker 自动跳过）：
   - nonce 首次占用成功、第二次拒绝，键带正 TTL；
   - 20 个并发 nonce 抢占只有 1 个成功；
   - 限流窗口内前 3 次通过、第 4 次拒绝，键带过期时间，窗口过期后重新放行；
   - Redis 不可达时 nonce 退回内存去重（首次通过、二次拒绝），限流按放行处理。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/gateway/barezen-gateway verify

gateway 99 个单元测试与 4 个 Redis 集成测试全部通过。

## 4. 文件

    backend/parent/pom.xml
    backend/gateway/barezen-gateway/pom.xml
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/RedisRateLimitStore.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/RedisSharedStoreIT.java

## 5. 对应提交

- fix: Redis 限流脚本参数并补真实 Redis 测试

# 第 186 步：退款预占补 PostgreSQL 并发集成测试

审计 A-033：退款额度预占依靠支付意图行锁串行化，单元测试只有单线程断言，
并发下是否超额、相同幂等键是否只生成一条记录没有在真实 PostgreSQL 上验证。
H2 对 `SELECT ... FOR UPDATE` 的锁行为与 PostgreSQL 不同，无法作为证据。

## 1. 改动

新增 `RefundReservationConcurrencyIT`，用 Testcontainers 启动 PostgreSQL 16，
通过 `@DynamicPropertySource` 指向容器数据库并执行完整 Flyway 迁移，
`@SpringBootTest` 加载真实服务、仓储与事务代理（无 Docker 自动跳过）：

1. `concurrentReservationsCannotExceedPaidAmount`：同一笔 1000 元成功支付，
   5 个线程同时以不同幂等键各预占 400 元。断言恰好 2 个成功、3 个返回
   `COMMON_INVALID_ARGUMENT`，该支付已预占金额为 800，落库退款记录为 2 条。
2. `concurrentReservationsWithSameIdempotencyKeyCreateOneRefund`：同一笔支付，
   5 个线程同时用相同幂等键预占 400 元。断言 5 个请求都成功且返回同一退款 ID，
   只有 1 个是首次预占，其余为重放，该支付只落库 1 条退款记录。

两个测试共用同一容器与迁移后的库，断言按支付意图 ID 过滤，避免互相干扰。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-payment-service verify

结果：106 个单元测试 + 3 个集成测试（含迁移 IT），全部通过。

## 3. 文件

    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/RefundReservationConcurrencyIT.java

## 4. 对应提交

- test: 退款预占补 PostgreSQL 并发集成测试

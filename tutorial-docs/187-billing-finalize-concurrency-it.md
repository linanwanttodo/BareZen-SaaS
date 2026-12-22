# 第 187 步：账单定稿补 PostgreSQL 并发集成测试

审计 A-033：账单定稿依赖账单行锁与计数器行锁分配正式编号。已有并发测试跑在
H2 上，无法验证 PostgreSQL 的行锁等待、`REQUIRES_NEW` 初始化事务冲突回滚
以及唯一约束行为。

## 1. 改动

新增 `BillingFinalizeConcurrencyIT`，用 Testcontainers 启动 PostgreSQL 16，
执行完整 Flyway 迁移后加载真实 `BillingService`（无 Docker 自动跳过）：

1. `concurrentFinalizeOnSeededPeriodAllocatesUniqueNumbers`：为已预置计数器
   的期间 `203707` 创建 5 张草稿账单并各加一条明细，5 个线程同时定稿。
   断言全部成功，编号格式为 `INV-203707-六位序号`，5 个编号互不重复且序号连续。
2. `concurrentFinalizeOnNewPeriodCreatesCounterOnce`：为未预置期间 `204103`
   创建 5 张草稿账单并同时定稿。断言全部成功且编号唯一连续，验证
   `InvoiceCounterInitializer` 的 `REQUIRES_NEW` 初始化在真实 PostgreSQL 上
   发生唯一键冲突时能被吸收并重新加锁读取。
3. `concurrentFinalizeSameInvoiceOnlyOneSucceeds`：同一张草稿账单由 2 个线程
   同时定稿。断言恰好 1 个成功、1 个返回 `COMMON_CONFLICT`，账单状态为
   `OPEN` 且编号格式正确。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-billing-service verify

结果：57 个单元测试 + 4 个集成测试（迁移 IT + 3 个并发用例），全部通过。

## 3. 文件

    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/BillingFinalizeConcurrencyIT.java

## 4. 对应提交

- test: 账单定稿补 PostgreSQL 并发集成测试

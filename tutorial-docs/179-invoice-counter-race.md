# 第 179 步：账单编号计数器并发初始化冲突

审计 A-071 / M-15：`BillingService.nextInvoiceNumber` 在 `invoice_counters`
没有当前期间行时，先查询为空再 `saveAndFlush` 新建。两个事务同时为同一新期间
定稿账单时，都会走到插入分支，后提交者因主键冲突失败，首个账单可能返回 500。
种子只预置到 2040 年，超过范围或测试/新库场景仍会触发。

## 1. 修复

1. 新增 `InvoiceCounterInitializer`，用
   `@Transactional(propagation = REQUIRES_NEW)` 在独立事务中补齐计数器行
   （`next_value = 0`）；插入冲突只回滚这个独立事务，不污染外层定稿事务。
2. `BillingService.nextInvoiceNumber` 查不到计数器时调用初始化器；若捕获到
   `DataIntegrityViolationException`，说明并发事务已插入，重新
   `findByPeriodForUpdate` 加悲观锁读取后再自增。
3. 自增与取号仍在同一悲观锁内，编号连续且不重复。

## 2. 测试

`BillingApiTest` 新增 `concurrentFinalizeAllocatesUniqueNumbersForNewPeriod`：
为未预置的新期间 `203707` 创建 4 张账单，用线程池和 `CountDownLatch`
同时发起定稿请求，断言全部返回 200 且 4 个账单编号互不相同。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-billing-service test

billing 57 个测试全部通过。

## 4. 文件

    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/counter/InvoiceCounterInitializer.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/service/BillingService.java
    backend/services/barezen-billing-service/src/test/java/com/barezen/saas/billing/BillingApiTest.java

## 5. 对应提交

- fix: 账单编号计数器并发初始化冲突

# 第 174 步：定时任务锁执行期间续租

审计 A-054：`DatabaseTaskLock` 的租约固定 5 分钟，只在 `tryAcquire` 时写入
一次 `locked_until`，执行期间不续租。订阅量很大、对账或 GC 导致单轮任务超过
5 分钟时，另一个实例会把锁接管过去，同一任务被并发执行，可能重复出账、重复
退款或重复投递。

## 1. 修复

1. `DatabaseTaskLock` 新增 `runIfAcquired(taskName, action)`：抢到锁后由单线程
   守护调度器按租约的三分之一周期（默认 5 分钟租约即 100 秒）执行续租，
   任务结束或抛出异常时都在 finally 里取消续租并释放锁。
2. 每次执行的租约对象把续租与释放放在同一监视器内：如果在途续租先执行，
   释放会排在它后面；如果释放先执行，续租看到已结束不会再延长锁。
3. 续租命中 0 行说明锁已被其他实例接管，记录
   `barezen.scheduler.lock.lost{task}` 指标和 ERROR 日志并停止续租；续租数据库
   异常计入 `barezen.scheduler.lock.failures{task,operation=renew}`。
4. `TaskLockConfiguration` 的锁 Bean 声明 `destroyMethod = "close"`，容器关闭
   时停止心跳线程。
5. 五个定时任务（订阅续期、支付意图过期、退款重试、通知回收、Webhook 重试）
   改为调用 `runIfAcquired`，不再手写 `tryAcquire` / `release`。

## 2. 测试

`DatabaseTaskLockTest` 新增两个用例：

- 300 毫秒租约下任务持续 700 毫秒，期间第二个实例抢锁和执行都被拒绝；
  任务结束后第二个实例可以正常拿到锁。
- 任务体抛出异常时锁仍被释放，第二个实例可以接管。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/platform/barezen-common-web test
    ./mvnw -o -B -pl backend/services/barezen-subscription-service,backend/services/barezen-payment-service,backend/services/barezen-notification-service,backend/services/barezen-webhook-service test

结果：common-web 42 个、subscription 81 个、payment 105 个、notification 44 个、
webhook 49 个测试全部通过。

## 4. 文件

    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/scheduling/DatabaseTaskLock.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/scheduling/TaskLockConfiguration.java
    backend/platform/barezen-common-web/src/test/java/com/barezen/saas/common/web/scheduling/DatabaseTaskLockTest.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/subscription/SubscriptionRenewalScheduler.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentIntentExpiryScheduler.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/RefundRetryScheduler.java
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/messaging/NotificationRecoveryScheduler.java
    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/delivery/WebhookRetryScheduler.java

## 5. 对应提交

- fix: 定时任务锁执行期间续租

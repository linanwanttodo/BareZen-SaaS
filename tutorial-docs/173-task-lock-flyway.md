# 第 173 步：任务锁表迁入 Flyway 并暴露故障

审计 A-053：`DatabaseTaskLock.tryAcquire` 首次调用时在运行期执行
`create table if not exists scheduler_locks`，并且把任何 `RuntimeException`
都折叠成“未抢到锁”返回 `false`。生产数据库账号若没有 CREATE 权限，或锁表
不可访问，订阅到期、退款重试、通知回收、Webhook 重试会永久静默停摆，日志里
只有一条 WARN。

## 1. 修复

1. 四个使用定时任务的服务各增加 Flyway 迁移，建表语句固定统一：
   - subscription：`V12__scheduler_locks.sql`
   - payment：`V11__scheduler_locks.sql`
   - notification：`V12__scheduler_locks.sql`
   - webhook：`V5__scheduler_locks.sql`
2. `DatabaseTaskLock` 删除运行期建表和 `tableReady` 标记。只有插入冲突
   （`DataIntegrityViolationException`）进入租约接管判断；其他数据库故障计入
   `barezen.scheduler.lock.failures{task,operation}` 指标、记录 ERROR 日志并抛出，
   不再伪装成锁被其他实例持有。释放锁失败同样计数并记录 ERROR。
3. 新增 `SchedulerLockHealthIndicator`，查询 `scheduler_locks` 是否可访问，失败
   返回 DOWN。四个服务的 `application.yml` 打开 `barezen.scheduling.lock-health-enabled`，
   并把 `schedulerLock` 加入 readiness 分组；其他没有定时任务的服务不注册该指标。
4. `TaskLockConfiguration` 注入 `MeterRegistry` 构造锁实例；`barezen-common-web`
   增加可选的 `spring-boot-health`、`micrometer-core` 依赖和测试用 H2。

## 2. 测试

1. `DatabaseTaskLockTest`（H2）：
   - 同一任务只有一个实例能持有，释放后可被接管；
   - 租约过期后可被其他实例接管；
   - 锁表缺失时 `tryAcquire` 抛出异常、指标计数加一、且不会在运行期建表；
   - 健康指标在有表时为 UP，无表时为 DOWN。
2. 四个服务的启动测试断言容器中存在名为 `schedulerLock` 的健康贡献者。
3. `WebhookMigrationPostgresIT` 改为断言 V1-V5 共 5 个脚本，并校验
   `scheduler_locks` 表存在。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/platform/barezen-common-web,backend/services/barezen-subscription-service,backend/services/barezen-payment-service,backend/services/barezen-notification-service,backend/services/barezen-webhook-service test
    ./mvnw -o -B -pl backend/services/barezen-webhook-service verify

结果：common-web 40 个、subscription 81 个、payment 105 个、notification 44 个、
webhook 49 个单元测试全部通过；`WebhookMigrationPostgresIT` 在 PostgreSQL 16
容器中通过（5 个脚本、锁表存在、重复迁移为空操作）。

另外在 PostgreSQL 16 容器里按顺序执行了三个服务全部迁移脚本验证方言兼容：
subscription 11 个、payment 11 个、notification 7 个，均成功执行且
`scheduler_locks` 表存在。

## 4. 文件

    backend/platform/barezen-common-web/pom.xml
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/scheduling/DatabaseTaskLock.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/scheduling/TaskLockConfiguration.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/scheduling/SchedulerLockHealthIndicator.java
    backend/platform/barezen-common-web/src/test/java/com/barezen/saas/common/web/scheduling/DatabaseTaskLockTest.java
    backend/services/barezen-subscription-service/src/main/resources/db/migration/V12__scheduler_locks.sql
    backend/services/barezen-subscription-service/src/main/resources/application.yml
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionServiceApplicationTest.java
    backend/services/barezen-payment-service/src/main/resources/db/migration/V11__scheduler_locks.sql
    backend/services/barezen-payment-service/src/main/resources/application.yml
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentServiceApplicationTest.java
    backend/services/barezen-notification-service/src/main/resources/db/migration/V12__scheduler_locks.sql
    backend/services/barezen-notification-service/src/main/resources/application.yml
    backend/services/barezen-notification-service/src/test/java/com/barezen/saas/notification/NotificationServiceApplicationTest.java
    backend/services/barezen-webhook-service/src/main/resources/db/migration/V5__scheduler_locks.sql
    backend/services/barezen-webhook-service/src/main/resources/application.yml
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookServiceApplicationTest.java
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookMigrationPostgresIT.java

## 5. 对应提交

- fix: 任务锁表迁入 Flyway 并上报故障

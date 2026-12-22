# 第 172 步：业务服务配置独立调度线程池

Spring Boot 的定时任务默认 `spring.task.scheduling.pool.size=1`，所有 `@Scheduled`
方法共用一个线程。订阅、支付、通知、Webhook 四个服务都已开启 `@EnableScheduling`：

- 订阅：结账对账、续费扫描、Outbox 派发
- 支付：退款重试、支付意图过期、Outbox 派发
- 通知：发送中记录恢复扫描
- Webhook：失败投递重试扫描

单个任务一旦被慢查询或下游超时拖住，其余定时任务就会整轮顺延；Outbox 派发间隔
只有 2 秒，对账和续费是分钟级，混在一个线程里会互相干扰。

## 1. 修复

四个服务的 `application.yml` 在 `spring` 下增加调度配置：

    spring:
      task:
        scheduling:
          pool:
            size: ${BAREZEN_SCHEDULER_POOL_SIZE:4}
          thread-name-prefix: barezen-sched-

线程池大小可用环境变量覆盖，默认 4，至少保证每个服务的多个定时任务可以并行执行；
线程名前缀统一为 `barezen-sched-`，日志里能直接区分定时任务线程。

## 2. 测试

四个服务的启动测试各增加 `scheduledTasksUseDedicatedPool`，从容器取出
`ThreadPoolTaskScheduler`，断言核心线程数不小于 4、线程名前缀为 `barezen-sched-`，
防止后续配置被改回单线程默认值。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-subscription-service,backend/services/barezen-payment-service,backend/services/barezen-notification-service,backend/services/barezen-webhook-service test

结果：subscription 80 个、payment 104 个、notification 43 个、webhook 48 个测试全部通过。
payment 测试日志中的 Outbox 投递失败 ERROR 是重试用例的预期输出。

## 4. 文件

    backend/services/barezen-subscription-service/src/main/resources/application.yml
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionServiceApplicationTest.java
    backend/services/barezen-payment-service/src/main/resources/application.yml
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentServiceApplicationTest.java
    backend/services/barezen-notification-service/src/main/resources/application.yml
    backend/services/barezen-notification-service/src/test/java/com/barezen/saas/notification/NotificationServiceApplicationTest.java
    backend/services/barezen-webhook-service/src/main/resources/application.yml
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookServiceApplicationTest.java

## 5. 对应提交

- fix: 业务服务配置独立调度线程池

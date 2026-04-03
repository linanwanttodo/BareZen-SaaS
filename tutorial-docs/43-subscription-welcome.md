# 第 43 步：订阅欢迎通知

本步让通知服务消费订阅创建事件，在支付回执之外发送欢迎邮件，
验证同一服务可以同时消费多个领域事件。

## 1. 本步目标

1. 新增订阅创建事件队列与死信队列。
2. 按客户 ID 读取邮箱并校验租户归属。
3. 使用 `welcome-email` 模板登记并发送消息。
4. 模板缺失或客户不存在时跳过，不阻塞消费。
5. 支付回执与欢迎通知互不影响。

## 2. 非目标

1. 不实现模板变量渲染。
2. 不实现欢迎邮件的定时发送与退订。
3. 不接入真实邮件渠道。

## 3. 前置条件

1. 已完成第 42 步。
2. 通知服务 dev 种子已包含 `welcome-email` 模板。

## 4. 新增或修改的文件

    backend/services/barezen-notification-service/
    ├── src/main/java/.../service/SubscriptionWelcomeService.java
    ├── src/main/java/.../messaging/SubscriptionCreatedNotificationListener.java
    ├── src/main/java/.../messaging/NotificationMessagingConfiguration.java
    └── src/test/java/.../NotificationEventTest.java

## 5. 拓扑

    barezen.events
      └── subscription.subscription.created
            ├── barezen.notification-service.subscription-created
            └── barezen.billing-service.subscription-created

两个消费者使用独立队列，互不竞争消息。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-notification-service -am test

    cd infrastructure
    docker compose --profile infra --profile backend up -d --build notification-service

## 7. 预期输出

通知模块 32 个测试通过：

    Tests run: 32, Failures: 0, Errors: 0, Skipped: 0

`NotificationEventTest` 5 个，新增订阅欢迎成功与客户缺失两种场景。

手工验证：

1. 完成一次托管结账。
2. 查询通知消息，出现 `welcome-email` 与 `payment-receipt` 两条 `SENT` 消息。

## 8. 设计取舍

1. 欢迎通知与支付回执使用不同模板与业务方法，避免分支膨胀。
2. 事件缺少客户或租户时直接确认，不进入死信队列。
3. 消息发送复用已有的原子抢占与状态机。
4. 订阅服务只发布事件，不直接调用通知服务。

## 9. 已知限制

1. 未实现多语言与模板变量。
2. 同一租户同一事件 ID 只会生成一条消息，唯一索引兜底并发重复投递。
3. 欢迎通知只覆盖订阅创建，未覆盖续费与升级。
4. 客户查询失败时跳过，可能丢失一次欢迎邮件；事件投递本身由 Outbox 保证至少一次。

## 对应提交

    feat: 发送订阅欢迎通知
    0425e06

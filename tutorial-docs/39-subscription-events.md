# 第 39 步：订阅生命周期事件

本步把订阅状态变化发布为领域事件，Webhook 服务统一消费，
租户可以订阅创建、取消、恢复、计划取消与逾期事件。

## 1. 本步目标

1. 订阅创建、立即取消、周期末取消、恢复与逾期在事务提交后发布事件。
2. 事件包含订阅 ID、租户、客户、套餐、价格、状态与周期，不包含邮箱等个人信息。
3. Webhook 服务新增订阅事件队列，按端点订阅列表过滤后投递。
4. 事件发布失败只记录日志，不影响订阅状态。
5. 关闭事件开关时完全不发布，便于测试与离线运行。

## 2. 非目标

1. 不实现 Outbox，进程崩溃时可能丢失提交后未发送的事件。
2. 不实现事件回放与补偿任务。
3. 不把订阅事件用于账单自动生成。

## 3. 前置条件

1. 已完成第 38 步。
2. RabbitMQ 正常运行。

## 4. 新增或修改的文件

    backend/services/barezen-subscription-service/
    ├── pom.xml                                             common-messaging 与 amqp
    ├── src/main/java/.../messaging/SubscriptionMessagingConfiguration.java
    ├── src/main/java/.../messaging/SubscriptionEventPublisher.java
    ├── src/main/java/.../service/SubscriptionService.java  发布事件
    ├── src/main/resources/application.yml                  Rabbit 与事件开关
    └── src/test/java/.../Subscription*Test.java            关闭事件

    backend/services/barezen-webhook-service/
    ├── src/main/java/.../messaging/WebhookMessagingConfiguration.java
    └── src/main/java/.../messaging/SubscriptionEventListener.java

    infrastructure/docker-compose.yml                        订阅服务 Rabbit 连接

## 5. 事件类型

| 事件 | 触发点 |
|---|---|
| `subscription.subscription.created` | 结账完成并创建订阅 |
| `subscription.subscription.cancel_scheduled` | 设置周期末取消 |
| `subscription.subscription.canceled` | 立即取消或周期到期执行取消 |
| `subscription.subscription.resumed` | 撤销周期末取消 |
| `subscription.subscription.past_due` | 周期结束未续费 |

事件字段：

```json
{
  "subscriptionId": "8a2b...",
  "tenantId": "1111...",
  "customerId": "2222...",
  "planId": "3333...",
  "priceId": "4444...",
  "status": "ACTIVE",
  "currentPeriodStart": "2026-11-28T00:00:00Z",
  "currentPeriodEnd": "2026-12-28T00:00:00Z",
  "detail": "checkoutSessionId=..."
}
```

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-subscription-service,backend/services/barezen-webhook-service -am test

    cd infrastructure
    docker compose --profile infra --profile backend up -d --build subscription-service webhook-service

## 7. 预期输出

订阅模块 31 个测试通过，Webhook 模块 24 个测试通过。

手工验证：

1. 创建订阅 `subscription.subscription.created` 的 Webhook 端点。
2. 完成一次托管结账。
3. 查询该端点投递记录，出现 `subscription.subscription.created`。

## 8. 设计取舍

1. 周期长度由已有周期起止时间推导，不额外保存计费周期字段。
2. 事件在事务提交后发布，与支付事件保持一致；失败只记录日志。
3. 订阅事件与支付事件使用各自队列，单个消费者故障不会影响另一个。
4. 事件 payload 只包含 ID 与状态，接收方按需回查详情。

## 9. 已知限制

1. 没有 Outbox，发布失败的事件不会自动补发。
2. Webhook 端点只支持精确事件名，没有通配符订阅。
3. 订阅逾期不自动续费，等待新的结账会话。
4. 未发布退款、账单与用量事件。

## 对应提交

    feat: 发布订阅生命周期事件
    6eaf905

# 第 47 步：订阅自动授予权益

本步让权益服务消费订阅创建与续费事件，按照套餐绑定的功能自动创建客户权益，
不再依赖人工授权。

## 1. 本步目标

1. 订阅创建与续费事件进入权益服务独立队列。
2. 按套餐 `planId` 读取套餐功能绑定。
3. 为每个功能创建一条当前周期的客户权益，限量取套餐配置。
4. 同一客户、功能与周期起点只授予一次，重复事件幂等。
5. 续费为新周期创建新的权益行。
6. 没有任何套餐功能时不做任何写入。

## 2. 非目标

1. 不实现权益降级与按比例迁移。
2. 不实现套餐升级时的差价计算。
3. 不实现功能项停用后的权益回收。

## 3. 前置条件

1. 已完成第 46 步。
2. 套餐已绑定功能项。

## 4. 新增或修改的文件

    backend/services/barezen-entitlement-service/
    ├── pom.xml                                      common-messaging 与 amqp
    ├── src/main/java/.../service/SubscriptionEntitlementService.java
    ├── src/main/java/.../messaging/EntitlementMessagingConfiguration.java
    ├── src/main/java/.../messaging/SubscriptionEntitlementListener.java
    ├── src/main/resources/application.yml
    └── src/test/java/.../SubscriptionEntitlementServiceTest.java

    infrastructure/docker-compose.yml                  Rabbit 连接与健康依赖

## 5. 事件与字段

消费：

- `subscription.subscription.created`
- `subscription.subscription.renewed`

使用字段：`tenantId`、`customerId`、`planId`、`currentPeriodStart`、`currentPeriodEnd`。

## 6. 处理流程

1. 解析事件并校验必填字段。
2. 查询套餐功能绑定，按功能编码升序。
3. 对每个功能检查同客户同周期是否已有权益。
4. 不存在则创建，限量取套餐配置，已用量为 0。
5. 续费事件使用新周期，自动生成新一行权益。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-entitlement-service -am test

    cd infrastructure
    docker compose --profile infra --profile backend up -d --build entitlement-service

## 8. 预期输出

权益模块 30 个测试通过。

手工验证：

1. 创建功能项并绑定到套餐。
2. 完成一次该套餐的托管结账。
3. 查询 `GET /admin-api/v1/entitlements/entitlements?customerId=...`。
4. 出现对应功能的 `ACTIVE` 权益，限量与套餐一致。

## 9. 设计取舍

1. 权益服务只按 ID 引用套餐，不调用目录服务，消费链路更短。
2. 周期起点作为幂等键的一部分，续费天然生成新权益。
3. 消费失败向上抛出，消息进入死信队列保留现场。
4. 关闭事件开关时不声明队列，测试不依赖 RabbitMQ。

## 10. 已知限制

1. 套餐功能变更不会回刷已授予权益。
2. 取消订阅不会回收当期权益，周期结束后自然失效。
3. 未实现功能项停用与权益冻结。
4. 权益授予没有通知与审计记录。

## 对应提交

    feat: 订阅自动授予权益
    bb22d9b

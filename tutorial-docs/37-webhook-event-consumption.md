# 第 37 步：事件驱动的 Webhook 投递

本步把 Webhook 服务从“人工登记投递”接到真实业务事件：支付成功后，
订阅了该事件的租户端点会自动收到签名请求，失败进入重试与死信流程。

## 1. 本步目标

1. 订阅 `payment.intent.succeeded`，按租户找到订阅了该事件的活跃端点。
2. 事件 ID 作为投递幂等键，重复消费不会重复投递。
3. 登记后立即尝试一次，失败写入重试时间，由定时任务继续推进。
4. 事件无法解析或处理异常时进入死信队列，不阻塞其他消息。
5. 端点未订阅某事件时，手动登记与自动投递都拒绝。

## 2. 非目标

1. 不实现 Outbox，支付事件发布失败仍只记录日志。
2. 不消费订阅、账单、用量等其他领域事件。
3. 不实现死信队列的自动补偿与人工回放界面。

## 3. 前置条件

1. 已完成第 36 步。
2. 本地基础设施中的 RabbitMQ 正常运行。

## 4. 新增或修改的文件

    backend/services/barezen-webhook-service/
    ├── pom.xml                                      新增 common-messaging 与 amqp
    ├── src/main/java/.../messaging/WebhookMessagingConfiguration.java
    ├── src/main/java/.../messaging/PaymentSucceededListener.java
    ├── src/main/java/.../service/WebhookService.java  新增 deliverEvent
    ├── src/main/resources/application.yml            队列、健康检查与开关
    └── src/test/java/.../WebhookApiTest.java         事件投递用例

    infrastructure/docker-compose.yml                  Rabbit 连接与健康依赖
    backend/contracts/.../EventEnvelope.java           注释更新

## 5. 拓扑

    barezen.events (topic)
      └── payment.intent.succeeded
            └── barezen.webhook-service.payment-succeeded
                  └── 失败 -> barezen.events.dlx
                        └── barezen.webhook-service.payment-succeeded.dlq

队列由 `TopologyDeclarer` 声明：durable、非排他、不自动删除，
业务队列带死信交换机，死信队列保留 14 天。

## 6. 处理流程

1. 监听器解析事件 Envelope，事件类型不符直接确认。
2. 按 `tenantId` 查询端点，只保留 ACTIVE 且订阅了该事件的端点。
3. 以 `eventId` 登记投递；已存在则跳过。
4. 新登记记录立即投递一次，签名覆盖时间戳、事件 ID、事件类型与 payload。
5. 失败写入 `RETRYING` 与下次重试时间；定时任务每 5 秒扫描到期记录。
6. 次数耗尽标记 `EXHAUSTED`，等待人工重试。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-webhook-service -am test

    cd infrastructure
    docker compose --profile infra --profile backend up -d --build webhook-service

检查队列：

    docker exec barezen-rabbitmq rabbitmqctl list_queues name messages

## 8. 预期输出

Webhook 模块 24 个测试通过：

    Tests run: 24, Failures: 0, Errors: 0, Skipped: 0

其中 `WebhookApiTest` 13 个，新增用例验证：同一事件只投递订阅端点一次，
重复调用不再新增投递。

手工验证：

1. 创建订阅 `payment.intent.succeeded` 的端点。
2. 走完一次托管结账支付。
3. 查询该端点投递记录，出现一条 `payment.intent.succeeded`，状态为
   `DELIVERED` 或 `RETRYING`。
4. 等待下一轮扫描，`attempts` 自动增加。

## 9. 设计取舍

1. 事件消费与 HTTP 投递在同一个消费者线程内完成，先保证正确性；
   高吞吐场景应拆成“登记”和“投递”两个阶段。
2. 投递失败不抛出到消息层，避免整条消息重投造成其他端点重复；
   失败由投递记录自己的重试机制处理。
3. 事件 payload 原样保存完整 Envelope，接收方可以按 `event_id` 去重。
4. `BACKOFF_MILLIS` 为 1、2、4、8 秒，配合 5 秒扫描间隔，实际间隔以扫描为准。

## 10. 已知限制

1. 只消费支付成功事件；订阅创建、退款、账单定稿尚未发布为事件。
2. 消费者进程崩溃留下的 `SENDING` 记录会在 5 分钟后由调度回收为 `RETRYING`。
3. 死信队列只保留消息，没有管理端查看与回放入口。
4. 端点地址仍允许 http，生产接入应只允许 https 并固定 DNS 解析结果。

## 对应提交

    feat: 消费支付事件并自动投递 Webhook
    b533087

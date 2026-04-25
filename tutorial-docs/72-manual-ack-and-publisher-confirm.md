# 第 72 步：消费手动确认与发布确认

本步把消息可靠性对齐设计文档：

1. 通知服务消费者从自动确认改为手动确认。
2. 处理失败接入 `RetryPolicy` 退避重试，超过次数进入死信队列。
3. Outbox 只有收到 broker publisher confirm 后才标记已发布。

## 1. 背景问题

设计文档要求消费端手动 ACK，且重试策略统一为 1、2、4、8 秒退避、最多 5 次投递。
实际实现却是：

1. `acknowledge-mode: auto`，方法抛异常时容器处理，`RetryPolicy` 没有任何生产引用。
2. Outbox 调度器 `convertAndSend` 后立即写 `publishedAt`。如果 broker 尚未落盘就崩溃，
   事件会丢失，Outbox 却显示已发布。

## 2. 手动确认消费

新增公共消费工具：

    backend/platform/barezen-common-messaging/
    └── src/main/java/com/barezen/saas/common/messaging/consumer/ManualAckEventConsumer.java

行为：

1. 事件体无法解析时 `basicReject(false)`，直接进入死信队列，不占重试次数。
2. 业务处理成功后 `basicAck`。
3. 处理抛出运行时异常时按 `RetryPolicy.backoffMillis(attempt)` 在线程内退避后重试，
   尝试 5 次仍失败则 `basicReject(false)` 进死信队列。
4. 退避等待被中断时恢复中断标记并 `basicNack(true)` 重新入队。

消费者改造为：

    @RabbitListener(queues = "#{@paymentSucceededQueue.name}")
    public void onMessage(Message message, Channel channel,
                          @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag)
            throws IOException {
        ManualAckEventConsumer.consume(message, channel, deliveryTag,
                "支付成功通知", paymentReceiptService::handle);
    }

四个通知消费者（支付成功、退款成功、退款失败、订阅创建）全部改为该模式。

配置同步修改：

    spring:
      rabbitmq:
        listener:
          simple:
            acknowledge-mode: manual
            default-requeue-rejected: false

通知业务本身已有按 `(tenantId, eventId)` 的唯一索引去重，
至少一次投递加上业务幂等，重试不会产生重复消息。

## 3. 发布确认

新增：

    backend/platform/barezen-common-messaging/
    └── src/main/java/com/barezen/saas/common/messaging/ConfirmedEventPublisher.java

    public static void publish(RabbitTemplate rabbitTemplate, EventEnvelope envelope) {
        CorrelationData correlation = new CorrelationData(envelope.eventId().toString());
        rabbitTemplate.convertAndSend(TopologyNames.EVENTS_EXCHANGE, envelope.eventType(),
                EventMessages.toMessage(envelope), correlation);
        CorrelationData.Confirm confirm = correlation.getFuture()
                .get(5, TimeUnit.SECONDS);
        if (confirm == null || !confirm.isAck()) {
            throw new IllegalStateException("broker 未确认事件");
        }
    }

两个 Outbox 调度器改用它发布：

    ConfirmedEventPublisher.publish(rabbitTemplate, envelope);
    event.setPublishedAt(Instant.now());

前提条件（已具备）：

    spring:
      rabbitmq:
        publisher-confirm-type: correlated

支付与订阅服务都已配置。确认等待 5 秒超时、nack 或连接异常都抛出运行时异常，
进入调度器已有的 1、2、4…60 秒退避与 10 次上限逻辑。

## 4. 新增或修改的文件

    backend/platform/barezen-common-messaging/
    ├── src/main/java/.../consumer/ManualAckEventConsumer.java
    ├── src/main/java/.../ConfirmedEventPublisher.java
    └── src/test/java/.../consumer/ManualAckEventConsumerTest.java

    backend/services/barezen-notification-service/
    ├── src/main/java/.../messaging/PaymentSucceededNotificationListener.java
    ├── src/main/java/.../messaging/RefundSucceededNotificationListener.java
    ├── src/main/java/.../messaging/RefundFailedNotificationListener.java
    ├── src/main/java/.../messaging/SubscriptionCreatedNotificationListener.java
    └── src/main/resources/application.yml

    backend/services/barezen-payment-service/
    └── src/main/java/.../outbox/PaymentOutboxDispatcher.java

    backend/services/barezen-subscription-service/
    └── src/main/java/.../outbox/SubscriptionOutboxDispatcher.java

## 5. 测试

新增 `ManualAckEventConsumerTest`：

1. 处理成功后 `basicAck`，且不 reject。
2. 报文不是合法 JSON 时 `basicReject(false)`，不调用业务。

复用现有 `EnvelopeCodec` 构造合法报文，mock `Channel` 断言确认行为。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl \
      backend/platform/barezen-common-messaging,\
      backend/services/barezen-payment-service,\
      backend/services/barezen-subscription-service,\
      backend/services/barezen-notification-service \
      -am test

## 7. 预期输出

四个模块测试全部通过，0 失败。公共消息模块包含新的手动确认测试。

## 8. 手工验证

1. 启动基础设施与通知服务，在 Rabbit 管理页确认队列消费者 prefetch 正常。
2. 触发支付成功事件，通知服务生成回执消息。
3. 在 Rabbit 管理页确认没有 unacked 消息堆积。
4. 临时让客户服务不可用，观察通知日志出现“处理失败，X 毫秒后重试”，
   退避为 1、2、4、8 秒，第 5 次失败后消息出现在死信队列。
5. 恢复服务后重新投递死信消息，回执正常生成。
6. 停止 Rabbit，触发支付，确认 Outbox 记录保持未发布并退避重试；
   Rabbit 恢复后事件发出且 `publishedAt` 才被写入。

## 9. 设计取舍

1. 在消费者线程内 sleep 退避，而不是重新入队。重新入队会让失败消息立刻回到队首，
   打乱其他消息的处理顺序；线程内退避简单且 prefetch=10 时影响可控。
2. 业务幂等由通知消息的唯一索引保证，手动确认层不重复做去重。
3. 发布确认等待 5 秒。Rabbit 正常情况下毫秒级返回，超时基本意味着连接故障，
   交给退避重试比长时间阻塞更合理。
4. Outbox 行级退避保持原状，本步只补齐“确认后才标记”这一缺口。

## 10. 对应提交

    ebee5d5 feat: 消费手动确认与发布确认

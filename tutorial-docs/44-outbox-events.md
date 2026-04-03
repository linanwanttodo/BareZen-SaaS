# 第 44 步：事件 Outbox

本步把支付与订阅事件从“事务提交后直接发送”改为 Outbox：
事件与业务状态在同一事务内写入，调度器负责投递与失败重试，
避免 broker 短暂不可用时事件永久丢失。

## 1. 本步目标

1. 支付与订阅服务各自新增 Outbox 表。
2. 事件发布只写 Outbox，不再在 afterCommit 直接调用 RabbitMQ。
3. 调度器扫描未发布事件，成功后标记发布时间。
4. 失败按指数退避重试，最长 60 秒，超过 10 次保留现场。
5. 关闭事件开关时不写 Outbox，测试与离线环境不依赖 broker。

## 2. 非目标

1. 不实现跨实例抢占锁；调度器按主键更新，重复投递由消费端幂等。
2. 不实现 Outbox 清理与归档任务。
3. 不实现死信回放。

## 3. 前置条件

1. 已完成第 43 步。
2. 支付库与订阅库已执行新增迁移。

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/resources/db/migration/V2__payment_outbox.sql
    ├── src/main/java/.../outbox/OutboxEventEntity.java
    ├── src/main/java/.../outbox/OutboxEventRepository.java
    ├── src/main/java/.../outbox/PaymentOutboxDispatcher.java
    ├── src/main/java/.../messaging/PaymentEventPublisher.java
    └── src/main/java/.../PaymentServiceApplication.java

    backend/services/barezen-subscription-service/
    ├── src/main/resources/db/migration/V3__subscription_outbox.sql
    ├── src/main/java/.../outbox/OutboxEventEntity.java
    ├── src/main/java/.../outbox/OutboxEventRepository.java
    ├── src/main/java/.../outbox/SubscriptionOutboxDispatcher.java
    └── src/main/java/.../messaging/SubscriptionEventPublisher.java

## 5. 表结构

    payment_outbox_events / subscription_outbox_events
      id uuid 主键
      event_id uuid 唯一
      event_type varchar(100)
      payload text            完整事件 Envelope
      attempts int
      next_attempt_at timestamptz
      published_at timestamptz
      created_at timestamptz

## 6. 处理流程

1. 业务事务内调用发布器，序列化 Envelope 写入 Outbox。
2. 事务提交后记录可见。
3. 调度器每 2 秒扫描 `published_at is null` 且到期的记录。
4. 投递成功写入 `published_at`。
5. 失败递增 `attempts`，按 1、2、4、8 秒退避，最长 60 秒。
6. 超过 10 次记录错误日志并保留记录，等待人工处理。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service,backend/services/barezen-subscription-service -am test

    cd infrastructure
    docker compose --profile infra --profile backend up -d --build payment-service subscription-service

## 8. 预期输出

支付 21 个测试、订阅 31 个测试通过。

手工验证：

    docker exec barezen-postgres psql -U postgres -d payment_db \
      -c "select event_type, published_at from payment_outbox_events order by created_at desc limit 3;"

    docker exec barezen-postgres psql -U postgres -d subscription_db \
      -c "select event_type, published_at from subscription_outbox_events order by created_at desc limit 3;"

完成一次结账后，两条记录都应有非空 `published_at`。

## 9. 设计取舍

1. Outbox 与业务同库同事务，避免分布式事务。
2. 调度器不持有长事务：扫描、投递、更新在同一短事务内完成。
3. 重复投递由消费端唯一键兜底，发布端不追求 exactly-once。
4. 事件载荷保存完整 Envelope，便于重放与排查。

## 10. 已知限制

1. 多实例调度器可能同时领取同一批记录，依靠消费端幂等，未实现 `FOR UPDATE SKIP LOCKED`。
2. 未实现 Outbox 清理，表会持续增长。
3. 超过重试次数的事件只记录日志，没有管理端查看与重放。
4. 账单与通知服务自身没有 Outbox，它们只消费事件。

## 对应提交

    feat: 使用 Outbox 可靠发布事件
    6979b51

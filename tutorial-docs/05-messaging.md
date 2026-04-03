# 第 05 步：添加消息基础与拓扑验证

> 本步只完成事件编解码、消息拓扑定义、重试策略和一次性测试队列支持，不创建常驻业务队列，不发布任何业务事件。

## 1. 本步目标

1. 新增 `barezen-common-messaging`：事件 Envelope 编解码、持久化消息构造、拓扑声明、重试策略。
2. 定义 `barezen.events` 与 `barezen.events.dlx` 两个 topic 交换机的命名与参数。
3. 固定队列命名规则：业务队列、死信队列、死信路由键。
4. 实现重试策略：指数退避 1/2/4/8 秒，最多投递 5 次。
5. 提供一次性测试队列，用于后续验证持久化、手动 ACK 和 DLX 路由。
6. 验证 Spring AMQP 4 与 Jackson 3 的组合可用。

## 2. 非目标

1. 不创建任何常驻业务队列，不发布业务事件。
2. 不实现 Outbox 重发和 Inbox 事务，业务阶段单独验收。
3. 不接入 RabbitMQ 连接，只有 payment 和 notification 在各自步骤接入。
4. 不实现 `event_failures` 表。
5. 不实现具体消费者。

## 3. 前置条件

1. 已完成第 01 至 04 步，`./mvnw verify` 通过。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/
├── bom/pom.xml                                       修改：登记消息模块
└── platform/
    ├── pom.xml                                       修改：追加消息模块
    └── barezen-common-messaging/
        ├── pom.xml
        └── src/
            ├── main/java/com/barezen/saas/common/messaging/
            │   ├── TopologyNames.java
            │   ├── TopologyDeclarer.java
            │   ├── EnvelopeCodec.java
            │   ├── EventMessages.java
            │   ├── EphemeralTopology.java
            │   └── consumer/
            │       ├── InboxGuard.java
            │       └── RetryPolicy.java
            └── test/java/com/barezen/saas/common/messaging/
                ├── TopologyDeclarerTest.java
                ├── EnvelopeCodecTest.java
                ├── EventMessagesTest.java
                ├── EphemeralTopologyTest.java
                └── consumer/RetryPolicyTest.java

tutorial-docs/
├── 05-messaging.md                                   新增
├── README.md                                         更新步骤索引
└── COMMIT_LEDGER.md                                  更新第 05 步状态
```

## 5. 执行命令

### 5.1 依赖

模块依赖 `spring-rabbit` 与 `tools.jackson.core:jackson-databind`（Jackson 3）。
Spring AMQP 与 Jackson 的版本由 Boot BOM 管理，模块不重复声明版本。

### 5.2 命名约定

```java
public static final String EVENTS_EXCHANGE = "barezen.events";
public static final String DLX_EXCHANGE = "barezen.events.dlx";

public static String consumerQueue(String consumerService, String purpose) {
    return "barezen." + consumerService + "." + purpose;
}

public static String deadLetterQueue(String consumerService, String purpose) {
    return consumerQueue(consumerService, purpose) + ".dlq";
}

public static String deadLetterRoutingKey(String consumerService, String purpose) {
    return "dlq." + consumerService + "." + purpose;
}
```

每个消费者使用独立队列，禁止多服务共享同一条业务队列。

### 5.3 拓扑声明

`TopologyDeclarer` 提供四个工厂方法：

| 方法 | 结果 |
|---|---|
| `eventsExchange()` | `barezen.events`，topic、durable |
| `dlxExchange()` | `barezen.events.dlx`，topic、durable |
| `consumerQueue(consumer, purpose)` | 业务队列，带死信交换机与死信路由键 |
| `deadLetterQueue(consumer, purpose)` | DLQ，TTL 14 天，不设置死信交换机 |

业务队列参数：

```text
durable=true
exclusive=false
auto-delete=false
x-dead-letter-exchange=barezen.events.dlx
x-dead-letter-routing-key=dlq.<consumer-service>.<purpose>
```

DLQ 参数：

```text
durable=true
x-message-ttl=1209600000
```

DLQ 不再设置死信交换机，避免死信循环。

### 5.4 事件编解码

`EnvelopeCodec` 使用 Jackson 3 编解码，字段名使用蛇形命名，与契约文档一致：

```java
private static final ObjectMapper MAPPER = JsonMapper.builder()
        .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
        .build();
```

Jackson 3 的两个实际差异需要注意：

1. `ObjectMapper.readValue` 不再抛受检 `IOException`，只抛 `JacksonException`。
2. 注解类不在 databind 内，契约模块保持零 Jackson 依赖，命名策略在编解码层统一设置。

### 5.5 持久化消息

`EventMessages.toMessage(envelope)` 生成持久化消息：

```java
properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
properties.setHeader(HEADER_EVENT_ID, envelope.eventId().toString());
properties.setHeader(HEADER_EVENT_TYPE, envelope.eventType());
```

失败头信息：`x-failure-code`、`x-failure-message`（截断到 512 字符）、`x-failed-at`、`x-service`、
`x-retry-count`、`x-trace-id`。

### 5.6 重试策略

```java
public static final int[] BACKOFF_MILLIS = {1_000, 2_000, 4_000, 8_000};
public static final int MAX_DELIVERIES = 5;
```

第 1 次失败等待 1 秒，第 2 次 2 秒，第 3 次 4 秒，第 4 次 8 秒；
第 5 次投递后 `backoffMillis` 返回 -1，表示拒绝消息并进入 DLQ。
不可重试异常直接进入 DLQ，不占用重试次数。默认预取数量为 10。

### 5.7 一次性测试队列

`EphemeralTopology` 生成 `barezen.test.<suffix>` 业务队列和对应 DLQ，
用于验证持久化、手动 ACK 和 DLX 路由。它不是常驻队列，验证后必须删除。

### 5.8 Inbox 预留

`InboxGuard` 只有接口契约：

```java
public interface InboxGuard {
    boolean alreadyProcessed(EventEnvelope envelope);
}
```

业务阶段由各消费服务在自己的数据库实现，骨架阶段不建 `inbox_events` 表。

### 5.9 构建与测试

```bash
./mvnw verify
```

## 6. 预期输出

```text
[INFO] BareZen Common Messaging .......................... SUCCESS
[INFO] BUILD SUCCESS
```

新增测试：

```text
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.messaging.TopologyDeclarerTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.messaging.EnvelopeCodecTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.messaging.EventMessagesTest
Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.messaging.EphemeralTopologyTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.messaging.consumer.RetryPolicyTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/platform/barezen-common-messaging -am verify
cat backend/platform/barezen-common-messaging/target/surefire-reports/*.txt
```

确认模块没有引入业务队列常驻定义：

```bash
grep -rn "barezen.subscription\|barezen.billing\|barezen.entitlement" \
  backend/platform/barezen-common-messaging/src/main/java || echo '无常驻业务队列'
```

## 8. 常见问题

**编译报 `在相应的 try 语句主体中不能抛出异常错误 java.io.IOException`。**
Jackson 3 的 `readValue` 不抛受检异常，只捕获 `JacksonException`。

**JSON 字段是驼峰而不是蛇形。**
`EventEnvelope` 是 record，需要在 Mapper 上设置
`PropertyNamingStrategies.SNAKE_CASE`，或在字段上显式指定名字。

**交换机自动删除被打开。**
`ExchangeBuilder.autoDelete()` 是启用自动删除，交换机不调用该方法即为不自动删除。

**`MessageProperties.CONTENT_TYPE_JSON` 找不到。**
使用 Spring AMQP 4 的 `MessageProperties` 常量，不要自己写字符串。

**队列名或路由键不符合约定。**
Routing Key 全小写点分隔，队列名格式 `barezen.<consumer-service>.<purpose>`，
DLQ 后缀 `.dlq`，死信路由键前缀 `dlq.`。

## 9. 提交说明

```text
提交说明：feat: 添加消息基础与拓扑验证
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加消息基础与拓扑验证
    6581a24

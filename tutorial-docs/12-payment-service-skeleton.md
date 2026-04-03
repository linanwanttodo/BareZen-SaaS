# 第 12 步：添加支付服务骨架（含 RabbitMQ 接入）

> 本步只完成服务骨架，不是完整业务实现。不包含支付订单、退款、渠道适配或任何支付业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-payment-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `payment_db`，独立用户 `payment_user`，独立 Flyway 目录。
3. 接入 RabbitMQ：声明 `barezen.events` 与 `barezen.events.dlx` 两个交换机。
4. 配置持久化投递、publisher confirms/returns、手动 ACK、预取 10。
5. readiness 纳入数据库与 RabbitMQ；liveness 不检查外部依赖。

## 2. 非目标

1. 不创建 payment_orders、refunds 等任何业务表。
2. 不实现支付渠道、回调验签、幂等或对账。
3. 不创建常驻业务队列，不发布业务事件；一次性测试队列在第 23 步验证后删除。

## 3. 前置条件

1. 已完成第 01 至 11 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 payment 模块
└── barezen-payment-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/payment/
        │   ├── PaymentServiceApplication.java
        │   ├── serviceinfo/
        │   │   ├── ServiceInfoProvider.java
        │   │   └── ServiceInfoController.java
        │   └── messaging/PaymentMessagingConfiguration.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/payment/
            └── PaymentServiceApplicationTest.java

tutorial-docs/
├── 12-payment-service-skeleton.md             新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 12 步状态
```

## 5. 执行命令

### 5.1 依赖差异

在第 11 步的服务骨架基础上追加：

```xml
<dependency>
    <groupId>com.barezen.saas</groupId>
    <artifactId>barezen-common-messaging</artifactId>
</dependency>
<dependency>
    <groupId>com.barezen.saas</groupId>
    <artifactId>barezen-event-contracts</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```

### 5.2 RabbitMQ 配置

```yaml
spring:
  rabbitmq:
    host: ${BAREZEN_RABBITMQ_HOST:127.0.0.1}
    port: ${BAREZEN_RABBITMQ_PORT:5672}
    username: ${BAREZEN_RABBITMQ_USERNAME:barezen}
    publisher-confirm-type: correlated
    publisher-returns: true
    listener:
      simple:
        acknowledge-mode: manual
        prefetch: 10
```

生产者开启确认与退回；消费端手动 ACK，处理成功且 Inbox 事务提交后才确认（业务阶段实现）。

### 5.3 拓扑声明

`PaymentMessagingConfiguration` 声明：

1. `RabbitAdmin`，由连接工厂创建。
2. `barezen.events` topic 交换机。
3. `barezen.events.dlx` topic 交换机。

两个交换机都是 durable、非自动删除、非排他。本步不声明业务队列。

### 5.4 健康检查

readiness 分组为 `readinessState,db,rabbit`，RabbitMQ 不可用时服务不就绪。
测试中显式关闭 Rabbit 健康指示器，并把分组改为 `readinessState,db`，
避免测试依赖外部 broker；真实连接验证在第 23 步执行。

### 5.5 构建

```bash
./mvnw -pl backend/services/barezen-payment-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Payment Service ............................ SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.payment.PaymentServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-payment-service -am verify
cat backend/services/barezen-payment-service/target/surefire-reports/*.txt
```

确认只声明交换机、没有常驻业务队列：

```bash
grep -rn 'QueueBuilder\|consumerQueue' backend/services/barezen-payment-service/src/main/java || echo '无常驻业务队列'
```

## 8. 常见问题

**测试报 `Included health contributor 'rabbit' in group 'readiness' does not exist`。**
测试里关闭了 `management.health.rabbit.enabled`，但分组仍引用 rabbit。
测试属性中增加 `management.endpoint.health.group.readiness.include=readinessState,db`。

**启动时 RabbitMQ 连接失败是否影响服务启动。**
RabbitAdmin 与连接工厂是懒连接，broker 不可用时启动不失败，readiness 会变为 DOWN。
生产环境应由编排系统判断就绪状态，不要让进程反复重启。

**为什么只让 payment 和 notification 接 RabbitMQ。**
设计规定本轮只验证消息基础设施，其余服务在业务阶段按需接入，禁止无差别共享队列。

## 9. 提交说明

```text
提交说明：feat: 添加支付服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加支付服务骨架
    e233567

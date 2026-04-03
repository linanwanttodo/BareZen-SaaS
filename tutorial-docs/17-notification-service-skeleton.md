# 第 17 步：添加通知服务骨架（含 RabbitMQ 接入）

> 本步只完成服务骨架，不是完整业务实现。不包含邮件发送、模板管理或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-notification-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `notification_db`，独立用户 `notification_user`，独立 Flyway 目录。
3. 接入 RabbitMQ：声明 `barezen.events` 与 `barezen.events.dlx`，手动 ACK，预取 10。
4. readiness 纳入数据库与 RabbitMQ；liveness 不检查外部依赖。
5. 至此 10 个服务骨架全部完成。

## 2. 非目标

1. 不创建 notification_templates 等任何业务表。
2. 不实现邮件适配器、模板渲染或发送状态管理。
3. 不注册真实消费者，不创建常驻业务队列。

## 3. 前置条件

1. 已完成第 01 至 16 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 notification 模块
└── barezen-notification-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/notification/
        │   ├── NotificationServiceApplication.java
        │   ├── serviceinfo/
        │   │   ├── ServiceInfoProvider.java
        │   │   └── ServiceInfoController.java
        │   └── messaging/NotificationMessagingConfiguration.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/notification/
            └── NotificationServiceApplicationTest.java

tutorial-docs/
├── 17-notification-service-skeleton.md        新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 17 步状态
```

## 5. 执行命令

### 5.1 依赖差异

在第 08 步的服务骨架基础上追加 `barezen-common-messaging`、`barezen-event-contracts`
和 `spring-boot-starter-amqp`。

### 5.2 RabbitMQ 配置

与 payment 相同的连接参数环境变量；消费端手动 ACK、预取 10。
作为消费端骨架验证服务，不开启 publisher confirms（无生产需求）。

### 5.3 拓扑声明

`NotificationMessagingConfiguration` 声明 `RabbitAdmin` 与两个交换机，与 payment 一致。
不声明业务队列，不注册 `@RabbitListener`。

### 5.4 构建

```bash
./mvnw -pl backend/services/barezen-notification-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Notification Service ....................... SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.notification.NotificationServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-notification-service -am verify
cat backend/services/barezen-notification-service/target/surefire-reports/*.txt
./mvnw verify
```

最后的 `./mvnw verify` 确认 10 个服务全部一起构建通过。

## 8. 常见问题

**测试报 readiness 分组缺少 rabbit。**
与第 12 步相同：测试属性加
`management.endpoint.health.group.readiness.include=readinessState,db`。

**通知服务为什么没有邮件发送能力。**
邮件适配器需要 SMTP 配置与真实发送目标，属于业务阶段。骨架阶段不伪造发送能力。

**10 个服务是否共享了代码。**
没有。服务之间只共享公共基础模块（错误契约、Web、安全、消息拓扑定义），
不共享 Repository、实体或内部 DTO。

## 9. 提交说明

```text
提交说明：feat: 添加通知服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加通知服务骨架
    5f2e01f

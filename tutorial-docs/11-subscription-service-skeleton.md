# 第 11 步：添加订阅服务骨架

> 本步只完成服务骨架，不是完整业务实现。不包含客户、结账会话、订阅状态机或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-subscription-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `subscription_db`，独立用户 `subscription_user`，独立 Flyway 目录。
3. 服务信息接口与 liveness/readiness 分离，沿用第 08 步确立的骨架标准。

## 2. 非目标

1. 不创建 customers、subscriptions、checkout_sessions 等任何业务表。
2. 不实现 Checkout Session 创建、订阅生命周期管理。
3. 不接 RabbitMQ（本服务的消息消费在业务阶段加入）。

## 3. 前置条件

1. 已完成第 01 至 10 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 subscription 模块
└── barezen-subscription-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/subscription/
        │   ├── SubscriptionServiceApplication.java
        │   └── serviceinfo/
        │       ├── ServiceInfoProvider.java
        │       └── ServiceInfoController.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/subscription/
            └── SubscriptionServiceApplicationTest.java

tutorial-docs/
├── 11-subscription-service-skeleton.md        新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 11 步状态
```

## 5. 执行命令

1. `backend/services/pom.xml` 追加 `<module>barezen-subscription-service</module>`。
2. 按第 08 步骨架标准创建本服务，三处差异：
   - 包名 `com.barezen.saas.subscription`，入口类 `SubscriptionServiceApplication`。
   - `spring.application.name=barezen-subscription-service`，Nacos Data ID 同名。
   - 数据源默认值 `subscription_db`、用户 `subscription_user`。

### 5.1 构建

```bash
./mvnw -pl backend/services/barezen-subscription-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Subscription Service ....................... SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.subscription.SubscriptionServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-subscription-service -am verify
cat backend/services/barezen-subscription-service/target/surefire-reports/*.txt
```

## 8. 常见问题

**订阅服务的 RabbitMQ 没有接入。**
这是设计决策：本轮只有 payment 和 notification 验证消息链路。subscription 在业务阶段
消费支付事件时才接入，骨架阶段不强制连接。

**测试里 H2 内存库名冲突。**
使用 `jdbc:h2:mem:subscription`，与其他服务隔离。

## 9. 提交说明

```text
提交说明：feat: 添加订阅服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加订阅服务骨架
    65161d6

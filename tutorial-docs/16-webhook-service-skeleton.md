# 第 16 步：添加 Webhook 服务骨架

> 本步只完成服务骨架，不是完整业务实现。不包含事件投递、HMAC 签名、重试或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-webhook-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `webhook_db`，独立用户 `webhook_user`，独立 Flyway 目录。
3. 服务信息接口与 liveness/readiness 分离，沿用第 08 步确立的骨架标准。

## 2. 非目标

1. 不创建 webhook_events、webhook_deliveries 等任何业务表。
2. 不实现 HMAC 签名、HTTP 投递、指数退避或死信处理。
3. 不接 RabbitMQ（本服务的外发消费在业务阶段加入）。

## 3. 前置条件

1. 已完成第 01 至 15 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 webhook 模块
└── barezen-webhook-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/webhook/
        │   ├── WebhookServiceApplication.java
        │   └── serviceinfo/
        │       ├── ServiceInfoProvider.java
        │       └── ServiceInfoController.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/webhook/
            └── WebhookServiceApplicationTest.java

tutorial-docs/
├── 16-webhook-service-skeleton.md             新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 16 步状态
```

## 5. 执行命令

1. `backend/services/pom.xml` 追加 `<module>barezen-webhook-service</module>`。
2. 按第 08 步骨架标准创建本服务，三处差异：
   - 包名 `com.barezen.saas.webhook`，入口类 `WebhookServiceApplication`。
   - `spring.application.name=barezen-webhook-service`，Nacos Data ID 同名。
   - 数据源默认值 `webhook_db`、用户 `webhook_user`。

### 5.1 构建

```bash
./mvnw -pl backend/services/barezen-webhook-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Webhook Service ............................ SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.webhook.WebhookServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-webhook-service -am verify
cat backend/services/barezen-webhook-service/target/surefire-reports/*.txt
```

## 8. 常见问题

**为什么没有 Webhook 签名实现。**
签名、验证 URL、防 SSRF、超时和重试都涉及真实投递目标，属于业务阶段内容。
骨架阶段连投递目标配置都不存在，不能伪造投递能力。

**测试里 H2 内存库名冲突。**
使用 `jdbc:h2:mem:webhook`，与其他服务隔离。

## 9. 提交说明

```text
提交说明：feat: 添加 Webhook 服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加 Webhook 服务骨架
    9344f3e

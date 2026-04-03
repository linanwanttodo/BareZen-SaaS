# 第 14 步：添加用量服务骨架

> 本步只完成服务骨架，不是完整业务实现。不包含用量上报、去重、聚合或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-usage-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `usage_db`，独立用户 `usage_user`，独立 Flyway 目录。
3. 服务信息接口与 liveness/readiness 分离，沿用第 08 步确立的骨架标准。

## 2. 非目标

1. 不创建 usage_events、usage_aggregates 等任何业务表。
2. 不实现用量上报、去重或聚合。
3. 不接 RabbitMQ（本服务的消息发布在业务阶段加入）。

## 3. 前置条件

1. 已完成第 01 至 13 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 usage 模块
└── barezen-usage-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/usage/
        │   ├── UsageServiceApplication.java
        │   └── serviceinfo/
        │       ├── ServiceInfoProvider.java
        │       └── ServiceInfoController.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/usage/
            └── UsageServiceApplicationTest.java

tutorial-docs/
├── 14-usage-service-skeleton.md               新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 14 步状态
```

## 5. 执行命令

1. `backend/services/pom.xml` 追加 `<module>barezen-usage-service</module>`。
2. 按第 08 步骨架标准创建本服务，三处差异：
   - 包名 `com.barezen.saas.usage`，入口类 `UsageServiceApplication`。
   - `spring.application.name=barezen-usage-service`，Nacos Data ID 同名。
   - 数据源默认值 `usage_db`、用户 `usage_user`。

### 5.1 构建

```bash
./mvnw -pl backend/services/barezen-usage-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Usage Service .............................. SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.usage.UsageServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-usage-service -am verify
cat backend/services/barezen-usage-service/target/surefire-reports/*.txt
```

## 8. 常见问题

**为什么用量服务没有用量表。**
骨架阶段不建业务表。业务阶段的 `usage_events` 必须带 `(tenant_id, event_id)` 唯一约束，
保留原始事件，不通过删除历史来修正用量。

**测试里 H2 内存库名冲突。**
使用 `jdbc:h2:mem:usage`，与其他服务隔离。

## 9. 提交说明

```text
提交说明：feat: 添加用量服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加用量服务骨架
    9db634a

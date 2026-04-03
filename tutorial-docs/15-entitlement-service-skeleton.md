# 第 15 步：添加权益服务骨架

> 本步只完成服务骨架，不是完整业务实现。不包含权益定义、配额、功能开关或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-entitlement-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `entitlement_db`，独立用户 `entitlement_user`，独立 Flyway 目录。
3. 服务信息接口与 liveness/readiness 分离，沿用第 08 步确立的骨架标准。

## 2. 非目标

1. 不创建 entitlement_definitions、customer_entitlements、quota_counters 等业务表。
2. 不实现权益分配、配额消耗、功能开关。
3. 不接 RabbitMQ（本服务的消息消费在业务阶段加入）。

## 3. 前置条件

1. 已完成第 01 至 14 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 entitlement 模块
└── barezen-entitlement-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/entitlement/
        │   ├── EntitlementServiceApplication.java
        │   └── serviceinfo/
        │       ├── ServiceInfoProvider.java
        │       └── ServiceInfoController.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/entitlement/
            └── EntitlementServiceApplicationTest.java

tutorial-docs/
├── 15-entitlement-service-skeleton.md         新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 15 步状态
```

## 5. 执行命令

1. `backend/services/pom.xml` 追加 `<module>barezen-entitlement-service</module>`。
2. 按第 08 步骨架标准创建本服务，三处差异：
   - 包名 `com.barezen.saas.entitlement`，入口类 `EntitlementServiceApplication`。
   - `spring.application.name=barezen-entitlement-service`，Nacos Data ID 同名。
   - 数据源默认值 `entitlement_db`、用户 `entitlement_user`。

### 5.1 构建

```bash
./mvnw -pl backend/services/barezen-entitlement-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Entitlement Service ........................ SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.entitlement.EntitlementServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-entitlement-service -am verify
cat backend/services/barezen-entitlement-service/target/surefire-reports/*.txt
```

## 8. 常见问题

**Entitlement 和 Usage 是同一件事吗。**
不是。Entitlement 表示客户拥有的功能和额度，Usage 表示实际消耗的数量。
业务阶段两者的表、接口和状态机必须分开。

**测试里 H2 内存库名冲突。**
使用 `jdbc:h2:mem:entitlement`，与其他服务隔离。

## 9. 提交说明

```text
提交说明：feat: 添加权益服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加权益服务骨架
    b43f78d

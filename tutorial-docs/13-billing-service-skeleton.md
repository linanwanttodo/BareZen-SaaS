# 第 13 步：添加账单服务骨架

> 本步只完成服务骨架，不是完整业务实现。不包含账单、账单明细、支付关联或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-billing-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `billing_db`，独立用户 `billing_user`，独立 Flyway 目录。
3. 服务信息接口与 liveness/readiness 分离，沿用第 08 步确立的骨架标准。

## 2. 非目标

1. 不创建 invoices、invoice_items 等任何业务表。
2. 不实现账单生成、作废、导出或 Credit Note。
3. 不接 RabbitMQ（本服务的消息消费在业务阶段加入）。

## 3. 前置条件

1. 已完成第 01 至 12 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 billing 模块
└── barezen-billing-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/billing/
        │   ├── BillingServiceApplication.java
        │   └── serviceinfo/
        │       ├── ServiceInfoProvider.java
        │       └── ServiceInfoController.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/billing/
            └── BillingServiceApplicationTest.java

tutorial-docs/
├── 13-billing-service-skeleton.md             新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 13 步状态
```

## 5. 执行命令

1. `backend/services/pom.xml` 追加 `<module>barezen-billing-service</module>`。
2. 按第 08 步骨架标准创建本服务，三处差异：
   - 包名 `com.barezen.saas.billing`，入口类 `BillingServiceApplication`。
   - `spring.application.name=barezen-billing-service`，Nacos Data ID 同名。
   - 数据源默认值 `billing_db`、用户 `billing_user`。

### 5.1 构建

```bash
./mvnw -pl backend/services/barezen-billing-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Billing Service ............................ SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.billing.BillingServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-billing-service -am verify
cat backend/services/barezen-billing-service/target/surefire-reports/*.txt
```

## 8. 常见问题

**账单服务为什么没有 RabbitMQ。**
本轮只有 payment 和 notification 验证消息链路。billing 在业务阶段消费订阅与用量事件时接入。

**金额字段没有出现在骨架里。**
骨架阶段不建业务表、不定义金额字段。金额必须用 BIGINT 最小货币单位，
在业务阶段随账单表一起引入。

## 9. 提交说明

```text
提交说明：feat: 添加账单服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加账单服务骨架
    cd70ad0

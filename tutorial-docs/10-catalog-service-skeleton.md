# 第 10 步：添加目录服务骨架

> 本步只完成服务骨架，不是完整业务实现。不包含产品、套餐、价格管理或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-catalog-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `catalog_db`，独立用户 `catalog_user`，独立 Flyway 目录。
3. 服务信息接口与 liveness/readiness 分离，沿用第 08 步确立的骨架标准。

## 2. 非目标

1. 不创建 products、plans、prices 等任何业务表。
2. 不实现产品、套餐、价格管理。
3. 不接 RabbitMQ（本服务无消息需求）。

## 3. 前置条件

1. 已完成第 01 至 09 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 catalog 模块
└── barezen-catalog-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/catalog/
        │   ├── CatalogServiceApplication.java
        │   └── serviceinfo/
        │       ├── ServiceInfoProvider.java
        │       └── ServiceInfoController.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/catalog/
            └── CatalogServiceApplicationTest.java

tutorial-docs/
├── 10-catalog-service-skeleton.md             新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 10 步状态
```

## 5. 执行命令

1. `backend/services/pom.xml` 追加 `<module>barezen-catalog-service</module>`。
2. 按第 08 步骨架标准创建本服务，三处差异：
   - 包名 `com.barezen.saas.catalog`，入口类 `CatalogServiceApplication`。
   - `spring.application.name=barezen-catalog-service`，Nacos Data ID 同名。
   - 数据源默认值 `catalog_db`、用户 `catalog_user`。

### 5.1 构建

```bash
./mvnw -pl backend/services/barezen-catalog-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Catalog Service ............................ SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.catalog.CatalogServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-catalog-service -am verify
cat backend/services/barezen-catalog-service/target/surefire-reports/*.txt
```

## 8. 常见问题

**服务名或数据源残留其他服务的值。**
检查 `spring.application.name`、`ServiceInfoProvider.SERVICE_NAME`、
`BAREZEN_DB_URL` 默认值三处，都必须是 catalog。

**测试里 H2 内存库名冲突。**
每个服务用独立库名（`jdbc:h2:mem:catalog`），避免并行测试串数据。

## 9. 提交说明

```text
提交说明：feat: 添加目录服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加目录服务骨架
    9cb9112

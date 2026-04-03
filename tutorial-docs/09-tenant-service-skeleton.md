# 第 09 步：添加租户服务骨架

> 本步只完成服务骨架，不是完整业务实现。不包含租户管理、应用管理、API Key 管理或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-tenant-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `tenant_db`，独立用户 `tenant_user`，独立 Flyway 目录。
3. 服务信息接口与 liveness/readiness 分离，与第 08 步相同的标准。

## 2. 非目标

1. 不创建 tenants、applications、api_credentials 等任何业务表。
2. 不实现租户创建、应用创建、API Key 签发或密钥轮换。
3. 不接 RabbitMQ（本服务无消息需求）。

## 3. 前置条件

1. 已完成第 01 至 08 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/services/
├── pom.xml                                    修改：追加 tenant 模块
└── barezen-tenant-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/
        ├── main/java/com/barezen/saas/tenant/
        │   ├── TenantServiceApplication.java
        │   └── serviceinfo/
        │       ├── ServiceInfoProvider.java
        │       └── ServiceInfoController.java
        ├── main/resources/
        │   ├── application.yml
        │   ├── application-dev.yml
        │   ├── application-prod.yml
        │   ├── logback-spring.xml
        │   └── db/migration/.gitkeep
        └── test/java/com/barezen/saas/tenant/
            └── TenantServiceApplicationTest.java

tutorial-docs/
├── 09-tenant-service-skeleton.md              新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 09 步状态
```

## 5. 执行命令

1. `backend/services/pom.xml` 追加 `<module>barezen-tenant-service</module>`。
2. 复制第 08 步确立的服务骨架标准到本服务，替换三处差异：
   - 包名 `com.barezen.saas.tenant`，入口类 `TenantServiceApplication`。
   - `spring.application.name=barezen-tenant-service`，Nacos Data ID 同名。
   - 数据源默认值 `jdbc:postgresql://127.0.0.1:5432/tenant_db`、用户 `tenant_user`。
3. 测试属性：dev profile、H2（`jdbc:h2:mem:tenant;MODE=PostgreSQL`）、禁用 Nacos 与 Flyway。

### 5.1 构建

```bash
./mvnw -pl backend/services/barezen-tenant-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Tenant Service ............................. SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.tenant.TenantServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-tenant-service -am verify
cat backend/services/barezen-tenant-service/target/surefire-reports/*.txt
```

## 8. 常见问题

**服务名没有改成 tenant。**
三个位置必须一致：`spring.application.name`、Nacos Data ID（`spring.config.import` 里）、
`ServiceInfoProvider` 的 `SERVICE_NAME` 常量。

**数据库默认值还是 identity_db。**
`application.yml` 中 `BAREZEN_DB_URL` 与 `BAREZEN_DB_USERNAME` 的默认值要改为 tenant_db 与 tenant_user，
与第 06 步初始化脚本中的库名、用户名一致。

**测试类名或包名残留 identity。**
包 `com.barezen.saas.tenant`，类 `TenantServiceApplicationTest`，H2 库名 `tenant`。

## 9. 提交说明

```text
提交说明：feat: 添加租户服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加租户服务骨架
    b590b9f

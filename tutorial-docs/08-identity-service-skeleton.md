# 第 08 步：添加身份服务骨架

> 本步只完成服务骨架，不是完整业务实现。不包含注册登录、JWT、RBAC、租户成员关系或任何业务接口。

## 1. 本步目标

1. 新增 `backend/services/barezen-identity-service`：独立启动入口、独立配置、独立测试。
2. 独立数据库 `identity_db`，独立用户 `identity_user`，独立 Flyway 目录 `db/migration`。
3. 服务信息接口 `GET /internal-api/v1/service-info`：数据来自 JDBC `DatabaseMetaData` 与 Flyway API。
4. 独立管理端口（默认 19090），liveness 不检查外部依赖，readiness 检查数据库。
5. 独立 Dockerfile。
6. `services` 聚合加入 Maven Reactor。

## 2. 非目标

1. 不创建 users、roles、permissions 等任何业务表。
2. 不实现注册、登录、JWT 签发、Refresh Token 或会话管理。
3. 不接 RabbitMQ（本服务无消息需求）。
4. `db/migration` 只有占位文件，不为验证迁移能力建无意义表。

## 3. 前置条件

1. 已完成第 01 至 07 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/
├── pom.xml                                    修改：聚合 services
└── services/
    ├── pom.xml                                新增：services 聚合
    └── barezen-identity-service/
        ├── pom.xml
        ├── Dockerfile
        └── src/
            ├── main/java/com/barezen/saas/identity/
            │   ├── IdentityServiceApplication.java
            │   └── serviceinfo/
            │       ├── ServiceInfoProvider.java
            │       └── ServiceInfoController.java
            ├── main/resources/
            │   ├── application.yml
            │   ├── application-dev.yml
            │   ├── application-prod.yml
            │   ├── logback-spring.xml
            │   └── db/migration/.gitkeep
            └── test/java/com/barezen/saas/identity/
                └── IdentityServiceApplicationTest.java

tutorial-docs/
├── 08-identity-service-skeleton.md            新增
├── README.md                                  更新步骤索引
└── COMMIT_LEDGER.md                           更新第 08 步状态
```

## 5. 执行命令

### 5.1 模块依赖

服务继承 `barezen-parent`，依赖公共模块（core、web、security、observability）、
API 契约、web/actuator/jdbc starter、Flyway（core + postgresql 方言）、PostgreSQL 驱动、
Nacos 发现与配置 starter。`spring-boot-maven-plugin` 启用 `repackage` 生成可执行 jar。

测试使用 H2（PostgreSQL 兼容模式）模拟数据库，不依赖外部环境。

### 5.2 服务信息接口

`ServiceInfoProvider` 的字段来源：

| 字段 | 来源 |
|---|---|
| databaseProduct / databaseVersion | `Connection.getMetaData()` |
| databaseCatalog | `Connection.getCatalog()` |
| flywayCurrentVersion / pending / applied | `Flyway.info()` |
| service / version / environment / startedAt | 常量、构建信息、Environment |

数据库不可用时字段返回 null 并记录警告，不伪造数据。接口路径 `/internal-api/v1/service-info`
只在内网可达，不进入网关路由表。

### 5.3 配置

```yaml
spring:
  application:
    name: barezen-identity-service
  config:
    import: ${SPRING_CONFIG_IMPORT:optional:nacos:barezen-identity-service.yaml?group=DEFAULT_GROUP}
  datasource:
    url: ${BAREZEN_DB_URL:jdbc:postgresql://127.0.0.1:5432/identity_db}
    username: ${BAREZEN_DB_USERNAME:identity_user}
  flyway:
    locations: classpath:db/migration

management:
  server:
    port: ${MANAGEMENT_PORT:19090}
  endpoint:
    health:
      group:
        liveness:
          include: livenessState
        readiness:
          include: readinessState,db
```

Nacos 配置使用 `spring.config.import`，`optional:` 前缀允许本地无 Nacos 启动。

### 5.4 测试

`IdentityServiceApplicationTest` 使用随机端口启动完整上下文（dev profile、H2、禁用 Nacos）：

1. `/internal-api/v1/service-info` 返回 2xx，包含服务名，不含 `jdbc:`、`username`、`password`。
2. `/actuator/health/liveness` 返回 UP，不依赖外部组件。

### 5.5 构建

```bash
./mvnw -pl backend/services/barezen-identity-service -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Identity Service ........................... SUCCESS
[INFO] BUILD SUCCESS
```

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.identity.IdentityServiceApplicationTest
```

## 7. 验证命令

```bash
./mvnw -pl backend/services/barezen-identity-service -am verify
cat backend/services/barezen-identity-service/target/surefire-reports/*.txt
```

确认配置不含敏感默认值以外的信息：

```bash
grep -n 'password' backend/services/barezen-identity-service/src/main/resources/application.yml
```

只应出现环境变量占位 `${BAREZEN_DB_PASSWORD:...}` 一行。

## 8. 常见问题

**测试启动失败，报“生产环境缺少安全配置”。**
非 dev profile 会触发 `SecurityStartupGuard`。测试属性中必须包含
`spring.profiles.active=dev`。

**`TestRestTemplate` 找不到。**
Boot 4 移除了该类。测试改用 JDK 内置 `java.net.http.HttpClient`，
端口通过 `@LocalServerPort`（`org.springframework.boot.test.web.server` 包）注入。

**Flyway 在零迁移文件时启动失败。**
空迁移目录配合 `validate-on-migrate` 在部分版本会告警；骨架阶段测试里显式
`spring.flyway.enabled=false`，生产路径的零迁移行为在第 23 步全量集成时实测。

**H2 报 PostgreSQL 语法错误。**
URL 必须带 `MODE=PostgreSQL`。骨架阶段没有迁移，此问题在业务阶段才可能出现。

## 9. 提交说明

```text
提交说明：feat: 添加身份服务骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加身份服务骨架
    45e6755

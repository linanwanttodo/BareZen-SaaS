# 第 02 步：添加公共核心与 API / 事件契约

> 本步只完成公共核心、API 契约和事件契约三个库，不包含 Web、安全、消息中间件或任何业务实现。

## 1. 本步目标

1. 新增 `barezen-common-core`：错误码契约、通用错误码、业务异常。
2. 新增 `barezen-api-contracts`：平台服务状态、环境信息和服务的自述信息。
3. 新增 `barezen-event-contracts`：统一事件 Envelope、事件类型常量和契约异常。
4. 在 BOM 中登记三个内部模块的版本，服务以后引用时不用写版本号。
5. 用单元测试锁住契约规则：服务名格式、状态列表不可变、事件类型格式、Trace Context 一致性。

## 2. 非目标

1. 不引入 Jackson、Spring Web、Spring Security、RabbitMQ 等依赖。
2. 不定义任何业务 DTO（租户、产品、订阅、支付等）。
3. 不发布事件，不创建队列。
4. 不实现统一响应包装和异常处理，那是第 03 步。
5. 不实现服务信息接口，只定义它的返回契约。

## 3. 前置条件

1. 已完成第 01 步，`./mvnw verify` 通过。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/
├── pom.xml                                        修改：追加 platform、contracts
├── bom/pom.xml                                    修改：登记三个内部模块版本
├── platform/
│   ├── pom.xml                                    新增：platform 聚合
│   └── barezen-common-core/
│       ├── pom.xml
│       └── src/
│           ├── main/java/com/barezen/saas/common/core/error/
│           │   ├── ErrorCode.java
│           │   ├── CommonErrorCode.java
│           │   └── BareZenException.java
│           └── test/java/com/barezen/saas/common/core/error/
│               └── BareZenExceptionTest.java
└── contracts/
    ├── pom.xml                                    新增：contracts 聚合
    ├── barezen-api-contracts/
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/com/barezen/saas/contracts/api/platform/
    │       │   ├── PlatformServiceStatus.java
    │       │   ├── ServiceStatusItem.java
    │       │   ├── ServiceStatusResponse.java
    │       │   ├── PlatformEnvironmentResponse.java
    │       │   └── ServiceInfoResponse.java
    │       └── test/java/com/barezen/saas/contracts/api/platform/
    │           └── PlatformContractsTest.java
    └── barezen-event-contracts/
        ├── pom.xml
        └── src/
            ├── main/java/com/barezen/saas/contracts/event/
            │   ├── EventContractException.java
            │   ├── EventEnvelope.java
            │   └── EventTypes.java
            └── test/java/com/barezen/saas/contracts/event/
                └── EventEnvelopeTest.java

tutorial-docs/
├── 02-contracts.md                                新增
├── README.md                                      更新步骤索引
└── COMMIT_LEDGER.md                               更新第 02 步状态
```

模块依赖方向：

```text
barezen-common-core      -> 仅 JDK
barezen-api-contracts    -> 仅 JDK + 测试库
barezen-event-contracts  -> 仅 JDK + 测试库
```

三个模块互不依赖，也不依赖任何服务实现。

## 5. 执行命令

### 5.1 在 Backend 聚合中登记新目录

`backend/pom.xml`：

```xml
<modules>
    <module>bom</module>
    <module>parent</module>
    <module>platform</module>
    <module>contracts</module>
</modules>
```

`platform/pom.xml` 与 `contracts/pom.xml` 都继承根 POM，`packaging` 为 `pom`，
只列子模块，不写依赖。

### 5.2 登记内部模块版本

在 `backend/bom/pom.xml` 的 `dependencyManagement` 中追加：

```xml
<dependency>
    <groupId>com.barezen.saas</groupId>
    <artifactId>barezen-common-core</artifactId>
    <version>${project.version}</version>
</dependency>
<dependency>
    <groupId>com.barezen.saas</groupId>
    <artifactId>barezen-api-contracts</artifactId>
    <version>${project.version}</version>
</dependency>
<dependency>
    <groupId>com.barezen.saas</groupId>
    <artifactId>barezen-event-contracts</artifactId>
    <version>${project.version}</version>
</dependency>
```

### 5.3 公共核心

源码目录：`backend/platform/barezen-common-core/src/main/java/com/barezen/saas/common/core/error/`。

1. `ErrorCode`：错误码接口，提供 `code()` 与 `defaultMessage()`。
2. `CommonErrorCode`：参数错误、未找到、冲突、未认证、无权限、内部错误。
3. `BareZenException`：持有错误码与不可变的字段级详情；消息不允许为空。

`BareZenException` 的关键实现：

```java
public BareZenException(ErrorCode errorCode, String message, Map<String, String> details, Throwable cause) {
    super(requireMessage(message), cause);
    this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    this.details = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(details, "details")));
}
```

异常消息会进入客户端响应，因此只放安全文案，不放 SQL、堆栈或内部地址。

### 5.4 API 契约

源码目录：`backend/contracts/barezen-api-contracts/src/main/java/com/barezen/saas/contracts/api/platform/`。

`ServiceInfoResponse` 只包含服务名、版本、环境、启动时间，以及来自
`DatabaseMetaData` 和 Flyway API 的非敏感信息：

```java
public record ServiceInfoResponse(
        String service,
        String version,
        String environment,
        Instant startedAt,
        String databaseProduct,
        String databaseVersion,
        String databaseCatalog,
        String flywayCurrentVersion,
        int flywayPendingMigrations,
        int flywayAppliedMigrations) {
}
```

不包含 JDBC URL、主机、端口、用户名、密码或注册中心实例详情。
`ServiceStatusResponse` 只包含服务名、`UP`/`DOWN`/`UNKNOWN` 和检查时间。

### 5.5 事件契约

源码目录：`backend/contracts/barezen-event-contracts/src/main/java/com/barezen/saas/contracts/event/`。

`EventEnvelope` 是 record，紧凑构造器承担全部校验：

1. `eventType` 匹配 `^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*)+$`。
2. `eventVersion >= 1`。
3. `traceId` 为 32 位小写十六进制。
4. `traceParent` 匹配 `00-<32 hex>-<16 hex>-<2 hex>`。
5. `traceId` 与 `traceParent` 中的 trace id 一致。
6. `data` 防御性复制为不可变 Map。

`EventTypes` 提供支付、订阅、账单、用量、权益的事件类型常量，取值与 Routing Key 一致。
骨架阶段只定义，不发布。

### 5.6 构建与测试

```bash
./mvnw verify
```

## 6. 预期输出

Reactor 中包含新增的四个构建节点：

```text
[INFO] BareZen Common Core ................................ SUCCESS
[INFO] BareZen-SaaS Platform Modules ...................... SUCCESS
[INFO] BareZen API Contracts .............................. SUCCESS
[INFO] BareZen Event Contracts ............................ SUCCESS
[INFO] BareZen-SaaS Contracts ............................. SUCCESS
[INFO] BUILD SUCCESS
```

单元测试共 14 个，全部通过：

```text
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.core.error.BareZenExceptionTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.contracts.api.platform.PlatformContractsTest
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.contracts.event.EventEnvelopeTest
```

## 7. 验证命令

单独构建契约模块：

```bash
./mvnw -pl backend/contracts/barezen-event-contracts -am verify
```

查看测试报告：

```bash
cat backend/contracts/barezen-event-contracts/target/surefire-reports/*.txt
```

确认契约中不含敏感字段：

```bash
grep -rniE 'password|secret|jdbc:|token' \
  backend/contracts/barezen-api-contracts/src/main/java || echo '无敏感字段'
```

## 8. 常见问题

**Maven 提示找不到内部模块版本。**
三个模块必须同时出现在 `backend/bom/pom.xml` 的 `dependencyManagement` 中，并且 `backend/pom.xml`
已聚合 `platform` 和 `contracts`。单独构建某个模块时加 `-am`。

**事件类型大小写不一致。**
`eventType` 必须全小写、点分隔，和 RabbitMQ Routing Key 完全一致。测试里已有格式断言。

**record 的紧凑构造器里给参数重新赋值没有生效。**
record 紧凑构造器的参数就是字段赋值来源，直接给参数重新赋值（如 `data = List.copyOf(data)`）即可，
再写 `this.data = ...` 会编译失败。

**数据库不可用时服务信息怎么返回。**
契约允许 `databaseProduct`、`databaseVersion`、`databaseCatalog` 和 `flywayCurrentVersion` 为 `null`，
但迁移计数不能为负。服务实现时不要伪造数据库信息。

## 9. 提交说明

```text
提交说明：feat: 添加 API 与事件契约
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加 API 与事件契约
    50bde46

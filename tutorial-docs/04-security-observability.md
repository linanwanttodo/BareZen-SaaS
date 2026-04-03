# 第 04 步：添加安全上下文与可观测性基础

> 本步只完成 Trace 上下文、生产安全配置守卫、日志脱敏和指标通用标签，不实现登录、JWT 签发、API Key 签发或真实业务鉴权。

## 1. 本步目标

1. 新增 `barezen-common-security`：Trace 上下文过滤器、安全配置属性、生产环境启动守卫。
2. 新增 `barezen-common-observability`：日志脱敏转换器、指标通用标签（service、environment）。
3. 两个模块都通过 Spring Boot 自动配置生效，服务无需重复声明。
4. 验证：默认不信任外部 `traceparent`、生产缺少安全配置时启动失败、日志中的密码和连接串被脱敏。

## 2. 非目标

1. 不引入 Spring Security 的登录流程、JWT 签发或 API Key 签发。
2. 不实现网关的 Trace 边界（第 07 步）和 CORS（第 07 步）。
3. 不配置 OpenTelemetry Collector 导出，Collector 在基础设施步骤加入。
4. 不接入数据库、消息队列或缓存。
5. 不实现租户隔离和权限判定，业务阶段再补。

## 3. 前置条件

1. 已完成第 01 至 03 步，`./mvnw verify` 通过。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/
├── bom/pom.xml                                            修改：登记两个模块
└── platform/
    ├── pom.xml                                            修改：追加两个子模块
    ├── barezen-common-security/
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/com/barezen/saas/common/security/
    │       │   ├── trace/TraceIds.java
    │       │   ├── trace/TraceContextFilter.java
    │       │   ├── guard/BareZenSecurityProperties.java
    │       │   ├── guard/SecurityStartupGuard.java
    │       │   └── autoconfigure/BareZenSecurityAutoConfiguration.java
    │       ├── main/resources/META-INF/spring/
    │       │   └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
    │       └── test/java/com/barezen/saas/common/security/
    │           ├── trace/TraceContextFilterTest.java
    │           └── guard/SecurityStartupGuardTest.java
    └── barezen-common-observability/
        ├── pom.xml
        └── src/
            ├── main/java/com/barezen/saas/common/observability/
            │   ├── logging/SensitiveDataConverter.java
            │   ├── metrics/CommonTagContributor.java
            │   └── autoconfigure/BareZenObservabilityAutoConfiguration.java
            ├── main/resources/META-INF/spring/
            │   └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
            └── test/java/com/barezen/saas/common/observability/
                ├── logging/SensitiveDataConverterTest.java
                └── metrics/CommonTagContributorTest.java

tutorial-docs/
├── 04-security-observability.md                          新增
├── README.md                                              更新步骤索引
└── COMMIT_LEDGER.md                                       更新第 04 步状态
```

## 5. 执行命令

### 5.1 登记模块

`backend/platform/pom.xml`：

```xml
<modules>
    <module>barezen-common-core</module>
    <module>barezen-common-web</module>
    <module>barezen-common-security</module>
    <module>barezen-common-observability</module>
    <module>barezen-common-test</module>
</modules>
```

在 `backend/bom/pom.xml` 中为两个新模块登记版本。

### 5.2 Trace 上下文

`TraceContextFilter` 的默认行为：

1. 默认 **不信任** 客户端传入的 `traceparent`，每个请求生成新的 traceId 和 spanId。
2. 只有显式配置 `barezen.security.trust-incoming-trace-parent=true` 才继续上游 trace，
   该值只允许在可信内部链路开启。
3. 写入 MDC 的 `traceId`、`spanId`、`requestId` 供日志和错误响应使用，请求结束后清理。
4. 响应始终返回 `X-Request-Id` 与新的 `traceparent`。

关键代码：

```java
if (trustIncomingTraceParent && upstream != null && TRACE_PARENT_FORMAT.matcher(upstream).matches()) {
    // 可信内部调用：继续上游 trace，保证跨服务链路连续
    traceId = upstream.substring(3, 35);
} else {
    traceId = TraceIds.newTraceId();
}
```

`TraceIds` 使用 32 位和 16 位小写十六进制，符合 W3C Trace Context 格式。

### 5.3 生产安全配置守卫

`BareZenSecurityProperties` 前缀为 `barezen.security`，包含：

```text
authentication-enabled            是否启用认证，骨架阶段仅 dev 允许 false
trust-incoming-trace-parent       是否信任上游 traceparent
cors-allowed-origins              CORS 白名单
jwt-public-key / jwt-issuer / jwt-audience
api-key-config
```

`SecurityStartupGuard` 在应用就绪时检查：

1. `dev` profile：关闭认证只记录一条警告，明确“仅限本地开发环境使用”。
2. 非 dev profile：缺少 JWT、API Key 或 CORS 配置时直接抛出 `IllegalStateException`，
   启动失败，不提供无认证回退。

### 5.4 日志脱敏

`SensitiveDataConverter` 是 Logback 的 `MessageConverter`，在服务中通过
`logback-spring.xml` 引用：

```xml
<conversionRule conversionWord="msg"
                converterClass="com.barezen.saas.common.observability.logging.SensitiveDataConverter"/>
```

脱敏范围：

| 模式 | 示例 |
|---|---|
| 键值密钥 | `password: "xxx"`、`api_key=xxx` |
| JDBC 连接串 | `jdbc:postgresql://host/db` |
| Bearer Token | `Authorization: Bearer xxx` |
| 银行卡号 | 13 至 19 位连续数字 |

### 5.5 指标通用标签

`CommonTagContributor` 从 `spring.application.name` 读取服务名，从激活 profile 读取环境，
为所有指标附加 `service` 和 `environment` 标签。`application` 与 `instance` 由 Spring Boot 默认提供。
禁止把租户 ID、用户 ID、邮箱、支付单号等值作为标签。

Spring Boot 4 中 `MeterRegistryCustomizer` 位于
`org.springframework.boot.micrometer.metrics.autoconfigure`，因此模块显式依赖
`spring-boot-micrometer-metrics`。

### 5.6 构建与测试

```bash
./mvnw verify
```

## 6. 预期输出

```text
[INFO] BareZen Common Security ............................ SUCCESS
[INFO] BareZen Common Observability ....................... SUCCESS
[INFO] BUILD SUCCESS
```

新增测试：

```text
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.security.trace.TraceContextFilterTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.security.guard.SecurityStartupGuardTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.observability.logging.SensitiveDataConverterTest
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.observability.metrics.CommonTagContributorTest
```

运行安全测试时，控制台会出现“生产环境缺少安全配置”的 ERROR 日志，这是断言触发的预期输出。

## 7. 验证命令

```bash
./mvnw -pl backend/platform/barezen-common-security -am verify
./mvnw -pl backend/platform/barezen-common-observability -am verify
```

查看报告：

```bash
cat backend/platform/barezen-common-security/target/surefire-reports/*.txt
cat backend/platform/barezen-common-observability/target/surefire-reports/*.txt
```

## 8. 常见问题

**测试读取 MDC 得到 null。**
过滤器在请求结束时清理 MDC。需要在过滤器链内部读取，而不是在 `doFilter` 返回之后断言。

**生产环境一启动就失败。**
这是设计行为：非 dev 必须提供 `barezen.security.jwt-public-key`、`jwt-issuer`、`jwt-audience`、
`api-key-config` 和 `cors.allowed-origins`。开发环境用 `--spring.profiles.active=dev`。

**外部传入的 traceparent 没有生效。**
默认 `trust-incoming-trace-parent=false`。只有可信内部链路才允许开启，网关边界始终生成新 trace。

**日志没有脱敏。**
`SensitiveDataConverter` 需要服务在自己的 `logback-spring.xml` 中注册为 `msg` 转换器，
仅引入依赖不会自动替换 Logback 的消息模式。

**Boot 4 找不到 `MeterRegistryCustomizer`。**
该类已从 `org.springframework.boot.actuate.autoconfigure.metrics` 移到
`org.springframework.boot.micrometer.metrics.autoconfigure`，并需要 `spring-boot-micrometer-metrics` 依赖。

## 9. 提交说明

```text
提交说明：feat: 添加安全与可观测性基础
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加安全与可观测性基础
    03860e4

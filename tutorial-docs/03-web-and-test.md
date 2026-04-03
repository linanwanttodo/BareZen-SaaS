# 第 03 步：添加统一 Web 基础设施与测试基座

> 本步只完成 JSON 响应包装、错误结构、异常处理和测试断言库，不包含安全过滤、Trace 上下文、服务或前端代码。

## 1. 本步目标

1. 新增 `barezen-common-web`：统一成功/失败响应、分页结构、错误结构。
2. 实现 `GlobalExceptionHandler`：业务异常、参数校验异常、未知异常分别处理。
3. 通过 Spring Boot 自动配置注册异常处理器，服务引入依赖后直接生效。
4. 新增 `barezen-common-test`：敏感数据断言，供所有模块的测试使用。
5. 用 MockMvc 测试锁住响应结构和敏感信息不泄漏。

## 2. 非目标

1. 不实现 Trace Context 过滤器和请求 ID，那是第 04 步。
2. 不实现安全认证、CORS 或日志脱敏。
3. 不创建任何业务 Controller 或业务 DTO。
4. 不引入数据库、消息队列或缓存。
5. 不在服务中实际启用这些模块，服务骨架从第 08 步开始。

## 3. 前置条件

1. 已完成第 01、02 步，`./mvnw verify` 通过。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/
├── bom/pom.xml                                     修改：登记 common-web、common-test
└── platform/
    ├── pom.xml                                     修改：追加两个子模块
    ├── barezen-common-web/
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/com/barezen/saas/common/web/
    │       │   ├── MdcKeys.java
    │       │   ├── api/ApiResponse.java
    │       │   ├── api/ApiError.java
    │       │   ├── api/PageResponse.java
    │       │   ├── error/ErrorCodeStatusMapper.java
    │       │   ├── error/GlobalExceptionHandler.java
    │       │   └── autoconfigure/BareZenWebAutoConfiguration.java
    │       ├── main/resources/META-INF/spring/
    │       │   └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
    │       └── test/java/com/barezen/saas/common/web/error/
    │           └── GlobalExceptionHandlerTest.java
    └── barezen-common-test/
        ├── pom.xml
        └── src/
            ├── main/java/com/barezen/saas/common/test/
            │   └── SensitiveDataAssertions.java
            └── test/java/com/barezen/saas/common/test/
                └── SensitiveDataAssertionsTest.java

tutorial-docs/
├── 03-web-and-test.md                              新增
├── README.md                                       更新步骤索引
└── COMMIT_LEDGER.md                                更新第 03 步状态
```

## 5. 执行命令

### 5.1 登记模块

`backend/platform/pom.xml`：

```xml
<modules>
    <module>barezen-common-core</module>
    <module>barezen-common-web</module>
    <module>barezen-common-test</module>
</modules>
```

在 `backend/bom/pom.xml` 中为 `barezen-common-web`、`barezen-common-test` 登记版本。

### 5.2 统一响应结构

成功：

```json
{ "data": { "status": "ok" }, "error": null }
```

失败：

```json
{
  "data": null,
  "error": {
    "code": "COMMON_CONFLICT",
    "message": "状态冲突",
    "traceId": null,
    "timestamp": "2026-11-27T11:32:08Z",
    "details": { "status": "ACTIVE" }
  }
}
```

`ApiResponse` 提供 `ok(data)`、`ok()`、`failure(error)`；`ApiError` 校验错误码、消息和时间，
并把 `details` 复制成不可变 Map。`PageResponse` 统一分页字段：`items`、`page`、`size`、`total`。

### 5.3 异常处理

`GlobalExceptionHandler` 处理三类异常：

| 异常 | HTTP 状态 | 错误码 |
|---|---|---|
| `BareZenException` | 由 `ErrorCodeStatusMapper` 决定 | 业务错误码 |
| `MethodArgumentNotValidException` | 400 | `COMMON_INVALID_ARGUMENT` |
| `ConstraintViolationException` | 400 | `COMMON_INVALID_ARGUMENT` |
| 其他 `Exception` | 500 | `COMMON_INTERNAL_ERROR` |

未知异常只把堆栈写入服务端日志，响应中只有通用文案：

```java
@ExceptionHandler(Exception.class)
public ResponseEntity<ApiResponse<Void>> handleUnknownException(Exception exception) {
    // 未知异常只记录在服务端日志，客户端只看到通用错误
    log.error("未处理异常", exception);
    ApiError error = new ApiError(
            CommonErrorCode.INTERNAL_ERROR.code(),
            CommonErrorCode.INTERNAL_ERROR.defaultMessage(),
            currentTraceId(),
            Instant.now(),
            Map.of());
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ApiResponse.failure(error));
}
```

`currentTraceId()` 从 MDC 的 `traceId` 读取；第 04 步接入 Trace 过滤器后自动带值。

### 5.4 自动配置

服务不应在每个模块重复声明异常处理器。`barezen-common-web` 提供：

```java
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BareZenWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler barezenGlobalExceptionHandler() {
        return new GlobalExceptionHandler();
    }
}
```

并在 `src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
中登记该类。服务引入依赖后自动生效，且允许服务用自己的 Bean 覆盖。

### 5.5 测试基座

`barezen-common-test` 提供 `SensitiveDataAssertions.assertNoSensitiveData(text)`，
匹配密码、密钥、Authorization、JDBC 连接串、卡号和 CVV 等关键字，用于后续服务测试和验收。
该模块只允许以 `test` 作用域被依赖。

### 5.6 构建与测试

```bash
./mvnw verify
```

## 6. 预期输出

```text
[INFO] BareZen Common Core ................................ SUCCESS
[INFO] BareZen Common Web ................................. SUCCESS
[INFO] BareZen Common Test ................................ SUCCESS
[INFO] BUILD SUCCESS
```

新增测试全部通过：

```text
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.web.error.GlobalExceptionHandlerTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.common.test.SensitiveDataAssertionsTest
```

## 7. 验证命令

单独构建 Web 模块并跑测试：

```bash
./mvnw -pl backend/platform/barezen-common-web -am verify
```

查看报告：

```bash
cat backend/platform/barezen-common-web/target/surefire-reports/*.txt
```

确认自动配置文件存在：

```bash
cat backend/platform/barezen-common-web/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

## 8. 常见问题

**服务启动后异常仍然返回 Spring 默认错误页。**
检查 `AutoConfiguration.imports` 文件路径和类名是否正确；文件必须位于
`src/main/resources/META-INF/spring/`，每行一个自动配置类全限定名。

**未知异常的堆栈出现在了响应里。**
确认 `spring.mvc.problemdetails.enabled` 没有开启，并确认服务使用了本模块的处理器；
生产环境还应关闭详细错误页面。

**参数校验不生效。**
请求体参数前需要 `@Valid`，并且类路径中要有 `spring-boot-starter-validation`。
`barezen-common-web` 已经带入该依赖。

**`currentTraceId()` 一直是 null。**
第 04 步会加入 Trace 过滤器并向 MDC 写入 `traceId`。本步允许为 null，不要伪造。

**测试里 `jsonPath` 找不到字段。**
确认响应确实经过 `GlobalExceptionHandler`，且测试使用 `setControllerAdvice(...)` 注册了处理器。

## 9. 提交说明

```text
提交说明：feat: 添加统一 Web 基础设施
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加统一 Web 基础设施
    ae729ed

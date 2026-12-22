# 第 180 步：网关日志异常堆栈同样脱敏

审计 M-1 的遗留部分：第 165 步为 10 个业务服务注册了
`SensitiveThrowableConverter` 和 `%ex`，但网关的 `logback-spring.xml` 只有
消息脱敏，没有异常堆栈脱敏。网关路由、鉴权与上游连接异常里的 URL、令牌或
连接串会以默认 `ThrowableProxyConverter` 原样输出。

## 1. 修复

1. 网关 `logback-spring.xml` 增加 `ex` 转换规则，指向
   `com.barezen.saas.common.observability.logging.SensitiveThrowableConverter`。
2. 控制台日志模式改为 `... - %msg%n%ex`，显式输出经过脱敏的异常堆栈。

## 2. 测试

新增 `GatewayLogbackConfigurationTest`：读取网关 `logback-spring.xml`，
断言注册了 `ex` 转换器、使用 `SensitiveThrowableConverter`，且日志模式包含
`%msg%n%ex`。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/gateway/barezen-gateway test

gateway 99 个测试全部通过。

## 4. 文件

    backend/gateway/barezen-gateway/src/main/resources/logback-spring.xml
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/GatewayLogbackConfigurationTest.java

## 5. 对应提交

- fix: 网关日志异常堆栈同样脱敏

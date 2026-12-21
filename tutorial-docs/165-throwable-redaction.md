# 第 165 步：异常堆栈同样脱敏

上线审计 P2（M-1）：日志脱敏只处理消息文本，异常消息与堆栈仍可能带出
口令、令牌或 JDBC 连接串。

## 1. 修复

1. `SensitiveDataConverter` 抽出静态 `redact(String)`，消息与堆栈共用规则；
2. 新增 `SensitiveThrowableConverter`（继承 Logback ThrowableProxyConverter），
   对整段堆栈文本做脱敏；
3. 10 个服务的 logback 配置注册 `%ex` 转换器并在模式中输出。

## 2. 验证

新增用例：异常消息含 api_key 与 jdbc 连接串时，输出保留异常类型、
敏感值被掩盖；observability 模块测试全绿。

## 3. 文件

    backend/platform/barezen-common-observability/src/main/java/com/barezen/saas/common/observability/logging/SensitiveDataConverter.java
    backend/platform/barezen-common-observability/src/main/java/com/barezen/saas/common/observability/logging/SensitiveThrowableConverter.java
    backend/platform/barezen-common-observability/src/test/java/com/barezen/saas/common/observability/logging/SensitiveThrowableConverterTest.java
    backend/services/*/src/main/resources/logback-spring.xml

## 4. 对应提交

- fix: 异常堆栈同样脱敏

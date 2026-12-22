# 第 181 步：租户成员校验客户端透传 traceparent

审计 M-2 的遗留部分：第 169 步抽出了公共的 `TracePropagationInterceptor`，
但 common-web 里的 `TenantMembershipHttpClient` 仍自己创建 `RestClient`，
没有挂拦截器，租户范围校验调用租户服务时链路断开；订阅服务的
`RestClientFactory` 也还保留着一份内联复制代码，没有使用公共组件。

## 1. 修复

1. `TenantMembershipHttpClient` 构建 `RestClient` 时注册
   `TracePropagationInterceptor`，校验成员关系时透传 `traceparent` 与
   `X-Request-Id`。
2. 订阅服务 `RestClientFactory` 改用公共的 `TracePropagationInterceptor`，
   删除内联实现，内部客户端统一走一个组件。

## 2. 测试

新增 `TenantMembershipHttpClientTest`：启动本机临时 `HttpServer`，在 MDC 写入
traceId、spanId、requestId 后调用 `isMember`，断言请求头携带
`traceparent: 00-<traceId>-<spanId>-01` 与 `X-Request-Id`。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/platform/barezen-common-web test
    ./mvnw -o -B -pl backend/services/barezen-subscription-service test

common-web 43 个、subscription 87 个测试全部通过。

## 4. 文件

    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantMembershipHttpClient.java
    backend/platform/barezen-common-web/src/test/java/com/barezen/saas/common/web/security/TenantMembershipHttpClientTest.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/RestClientFactory.java

## 5. 对应提交

- fix: 租户成员校验客户端透传 traceparent

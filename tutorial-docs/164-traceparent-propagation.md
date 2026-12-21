# 第 164 步：服务间透传 traceparent

上线审计 P2（M-2/L-2）：`traceparent` 只写响应头，出站调用没有传播，
跨服务链路断开。

## 1. 修复

1. 订阅服务 `RestClientFactory` 增加请求拦截器：从 MDC 取 traceId/spanId，
   写入 `traceparent` 与 `X-Request-Id`；
2. 生产覆盖文件为全部服务开启 `BAREZEN_SECURITY_TRUST_INCOMING_TRACE=true`
   （dev compose 已开启），使被调用服务继续上游 trace；
3. 网关继续剥离客户端伪造的 trace 头（既有行为）。

## 2. 验证

订阅模块测试通过；生产 compose `config -q` 校验通过。

## 3. 已知剩余

其他服务的内部客户端（RestClient 直接构建）尚未统一接入该拦截器，
可在后续抽成 common-web 公共组件后批量接入。

## 4. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/client/RestClientFactory.java
    infrastructure/docker-compose.prod.yml

## 5. 对应提交

- fix: 服务间透传 traceparent
- docs: 补充链路透传教程

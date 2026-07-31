# 第 109 步：开放 API 写路径

第 108 步完成签名后，开放 API 仍然只有读接口。第三方服务端无法创建客户、
创建结账会话或上报用量，平台的核心集成方式仍然依赖管理台。本步补齐三条
写路径，租户一律来自 API Key 上下文，请求体不接受租户标识。

## 1. 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/open-api/v1/customers` | 在当前租户下创建客户，邮箱重复返回 409 |
| POST | `/open-api/v1/checkout/sessions` | 在当前租户下创建结账会话 |
| POST | `/open-api/v1/usage/records` | 在当前租户下上报用量事件 |

请求体不包含 `tenantId`；即使客户端传入也会被忽略。网关把 API Key 对应的
租户写入 `X-BareZen-Tenant-Id`，服务端据此校验客户与计量项的归属。

## 2. 归属与幂等

1. 创建客户：租户来自请求头，邮箱在租户内唯一；重复返回 `COMMON_CONFLICT`。
2. 创建结账会话：客户必须属于当前租户，否则返回 404；停用客户返回 409。
   结账会话状态为 `OPEN`，价格与金额仍由托管结账服务端读取目录后确定。
3. 上报用量：计量项必须属于当前租户，否则返回 404；幂等键按
   `(meter_id, idempotency_key)` 去重，重复上报返回同一事件，内容不一致返回冲突。
4. 新应用必须携带第 108 步的签名；旧应用没有签名密钥时仍只按 Key 认证。
   未签名请求返回 401。

## 3. 网关路由

新增显式路由：

    /open-api/v1/checkout/**  ->  /internal-api/v1/open/checkout/**
    /open-api/v1/customers/** ->  /internal-api/v1/open/customers/**
    /open-api/v1/usage/**     ->  /internal-api/v1/open/usage/**

三个前缀都只允许显式路径，不启用服务发现动态代理。签名过滤器在路由重写
之前执行，客户端签名使用公开路径与原始查询串。

## 4. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/OpenCreateCustomerRequest.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/OpenCreateCheckoutSessionRequest.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/OpenCheckoutController.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/OpenSubscriptionController.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionService.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionApiTest.java

    backend/services/barezen-usage-service/src/main/java/com/barezen/saas/usage/web/OpenUsageController.java
    backend/services/barezen-usage-service/src/main/java/com/barezen/saas/usage/service/UsageService.java
    backend/services/barezen-usage-service/src/test/java/com/barezen/saas/usage/UsageApiTest.java

    backend/gateway/barezen-gateway/src/main/resources/application.yml
    backend/gateway/barezen-gateway/src/main/resources/application-prod.yml
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/route/GatewayRouteConfigurationTest.java

## 5. 验证

受影响模块测试：

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -pl backend/services/barezen-subscription-service -am test
    ./mvnw -o -pl backend/services/barezen-usage-service -am test
    ./mvnw -o -pl backend/gateway/barezen-gateway -am test

结果：

    subscription  72 个测试，0 失败（新增开放客户与结账用例）
    usage         40 个测试，0 失败（新增开放用量用例）
    gateway       84 个测试，0 失败（新增 open-checkout 路由断言）

端到端验证（重新构建 gateway、subscription-service、usage-service 镜像后，
使用带签名的新应用）：

    POST /open-api/v1/customers            200，返回客户 ID
    POST /open-api/v1/checkout/sessions    200，返回 OPEN 会话
    POST /open-api/v1/usage/records        200，返回用量事件
    同一幂等键再次上报                     200，返回同一事件 ID
    不带签名的用量上报                     401

验证创建的应用最后已停用；测试客户、结账会话与用量事件保留在 dev 数据库。

## 6. 已知限制

1. 目录仍是平台共享模型，创建结账会话时不校验套餐与价格是否属于当前租户；
   Catalog 归属决策完成后需要补这一层校验。
2. 用量上报只校验计量项归属，不校验客户归属；客户 ID 在其他服务，
   当前按不透明标识处理。
3. 开放 API 仍受单实例内存限流与 Nonce 去重约束。
4. 写接口没有单独的幂等键请求头；客户按租户邮箱、用量按计量项幂等键去重，
   结账会话每次调用创建一个新会话。

## 对应提交

| 提交 | 说明 |
|---|---|
| ff154ef | feat: 开放 API 创建客户 |
| 0c5b135 | feat: 开放 API 创建结账会话 |
| f1b506a | feat: 开放 API 上报用量 |
| （本教程提交） | docs: 补充开放 API 写路径教程 |
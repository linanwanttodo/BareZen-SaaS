# 第 34 步：托管结账公开流程

本步把托管结账从占位页变成真实流程：买家拿到结账会话 ID 后查看商品、套餐、金额、
周期与到期时间，确认支付后完成支付意图与订阅，并返回成功跳转地址。

## 1. 本步目标

1. Catalog 服务新增内部结账详情查询，返回展示与校验所需的商品、套餐与价格数据。
2. Subscription 服务新增公开结账编排：安全会话视图与幂等支付。
3. 金额与币种只从 Catalog 读取，客户端提交的金额与币种一律忽略。
4. 支付意图使用 `checkout-{sessionId}` 幂等键；重复支付返回首次订阅，不重复确认。
5. 依赖不可用时返回 503 与统一错误结构，不伪造支付成功。
6. 网关新增公开路由 `/platform-api/v1/checkout/**`，重写到订阅服务内部路径。
7. 托管结账前端展示真实数据，提供支付成功、过期、无效与可重试错误状态。

## 2. 非目标

1. 不接入真实银行卡、钱包或第三方支付渠道，本地仍使用 manual 渠道。
2. 不实现优惠券、税费、多币种换算与发票生成。
3. 不实现登录、找回会话或买家账号体系。
4. 不缓存目录数据，不引入消息队列或分布式锁。
5. 不改动管理端页面、OpenAPI 文档站与其他服务。

## 3. 前置条件

1. 已完成第 33 步。
2. 各服务使用独立 PostgreSQL 库，本地端口为 Catalog 8083、Subscription 8084、
   Payment 8085。
3. 本地开发认证关闭；网关公开路由不要求令牌。

## 4. 新增或修改的文件

    backend/platform/barezen-common-core/
    └── src/main/java/.../error/CommonErrorCode.java          新增 SERVICE_UNAVAILABLE
    backend/platform/barezen-common-web/
    └── src/main/java/.../error/ErrorCodeStatusMapper.java    映射为 503
    backend/services/barezen-catalog-service/
    ├── src/main/java/.../web/CheckoutDetailView.java         结账详情视图
    ├── src/main/java/.../web/InternalCatalogController.java  新增 checkout-detail
    ├── src/main/java/.../catalog/CatalogService.java         校验价格归属与 ACTIVE
    └── src/test/java/.../CatalogApiTest.java                 200/400/404/非 ACTIVE
    backend/services/barezen-subscription-service/
    ├── src/main/java/.../client/                             CatalogClient 与 PaymentClient
    ├── src/main/java/.../service/CheckoutService.java        公开结账编排
    ├── src/main/java/.../service/SubscriptionService.java    按会话查询已创建订阅
    ├── src/main/java/.../web/CheckoutController.java         公开结账接口
    ├── src/main/java/.../web/CheckoutSessionPublicView.java  安全视图
    ├── src/main/java/.../web/PayCheckoutRequest.java         可选渠道引用
    ├── src/main/java/.../web/PayCheckoutResponse.java        订阅结果
    ├── src/main/java/.../SubscriptionServiceApplication.java 注册客户端配置
    ├── src/main/resources/application.yml                    依赖地址与超时
    └── src/test/java/.../CheckoutApiTest.java                成功、幂等、过期与 503
    backend/gateway/barezen-gateway/
    ├── src/main/resources/application.yml                    新增 checkout-public
    ├── src/main/resources/application-prod.yml               新增 checkout-public
    └── src/test/java/.../GatewayRouteConfigurationTest.java
        src/test/java/.../GatewayAuthFilterTest.java
    infrastructure/docker-compose.yml                           订阅服务增加依赖地址
    frontend/packages/shared-types/src/index.ts                 结账会话与支付类型
    frontend/packages/api-client/src/index.ts                   会话查询与支付函数
    frontend/packages/api-client/test/checkout-api.test.ts      公开结账客户端测试
    frontend/apps/hosted-checkout/src/pages/CheckoutPage.vue    真实结账页
    frontend/apps/hosted-checkout/vite.config.ts                更新说明
    tutorial-docs/README.md                                     步骤索引
    tutorial-docs/COMMIT_LEDGER.md                              提交记录

## 5. 执行命令

### 5.1 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-subscription-service,backend/services/barezen-catalog-service,backend/gateway/barezen-gateway -am test

    cd frontend
    pnpm --filter @barezen/api-client test
    pnpm --filter @barezen/hosted-checkout build

### 5.2 依赖地址

订阅服务通过 `barezen.clients.catalog.base-url` 与 `barezen.clients.payment.base-url`
访问内部接口，默认值分别为 `http://127.0.0.1:8083` 与 `http://127.0.0.1:8085`。
compose 中覆盖为 `http://catalog-service:8080` 与 `http://payment-service:8080`。
RestClient 连接超时 2 秒、读取超时 5 秒。

## 6. 接口示例

### 6.1 Catalog 内部结账详情

    GET /internal-api/v1/catalog/checkout-detail?planId=...&priceId=...

价格必须属于该套餐；套餐不存在、价格不存在或价格不属于该套餐时返回 404，
标识格式非法或缺少参数时返回 400。产品、套餐或价格任一非 ACTIVE 时仍返回 200，
但 `active` 为 false。

    {
      "data": {
        "productId": "0f5a9d1e-1111-4222-8333-444455556666",
        "productName": "专业版产品",
        "planId": "1a6b8c2f-2222-4333-8444-555566667777",
        "planName": "专业版月付",
        "billingInterval": "MONTH",
        "intervalCount": 1,
        "priceId": "2b7c9d3e-3333-4444-8555-666677778888",
        "unitAmount": 9900,
        "currency": "CNY",
        "active": true
      },
      "error": null
    }

### 6.2 公开会话查询

    GET /platform-api/v1/checkout/sessions/6f1c4a1e-0000-4000-8000-000000000001

    {
      "data": {
        "sessionId": "6f1c4a1e-0000-4000-8000-000000000001",
        "status": "OPEN",
        "expiresAt": "2026-11-28T00:30:00Z",
        "customerEmail": "buyer@example.com",
        "productName": "专业版产品",
        "planName": "专业版月付",
        "amount": 9900,
        "currency": "CNY",
        "billingInterval": "MONTH",
        "intervalCount": 1,
        "successUrl": "https://merchant.example.com/success",
        "cancelUrl": "https://merchant.example.com/cancel",
        "subscriptionId": null,
        "completedAt": null
      },
      "error": null
    }

会话不存在返回 404；标识格式非法返回 400；OPEN 且已过期、EXPIRED 或 CANCELED
返回 409。响应不含 tenantId、customerId、planId、priceId 或 paymentReference。

### 6.3 公开支付

    POST /platform-api/v1/checkout/sessions/6f1c4a1e-0000-4000-8000-000000000001/pay
    Content-Type: application/json

    {"providerReference": "manual-ref-001"}

    {
      "data": {
        "subscriptionId": "8a2b3c4d-0000-4000-8000-000000000002",
        "status": "ACTIVE",
        "successUrl": "https://merchant.example.com/success"
      },
      "error": null
    }

请求体的 `amount` 与 `currency` 即使被提交也不会使用。重复支付直接返回首次创建的订阅；
已成功的支付意图不会重复确认。目录或支付服务不可用时返回 503：

    {
      "data": null,
      "error": {
        "code": "COMMON_SERVICE_UNAVAILABLE",
        "message": "目录服务暂时不可用",
        "traceId": null,
        "timestamp": "2026-11-28T00:00:00Z",
        "details": {"service": "目录服务"}
      }
    }

### 6.4 网关路由

    - id: checkout-public
      uri: ${BAREZEN_SUBSCRIPTION_URI:http://127.0.0.1:8084}
      predicates:
        - Path=/platform-api/v1/checkout/**
      filters:
        - RewritePath=/platform-api/v1/checkout(?<segment>.*), /internal-api/v1/checkout${segment}

`/platform-api/` 不在认证过滤器的保护前缀内，公开结账请求不会要求令牌。

## 7. 测试结果

    backend/services/barezen-subscription-service
    Tests run: 31, Failures: 0, Errors: 0, Skipped: 0
    CheckoutApiTest: 9

    backend/services/barezen-catalog-service
    Tests run: 32, Failures: 0, Errors: 0, Skipped: 0
    CatalogApiTest: 17

    backend/gateway/barezen-gateway
    Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
    GatewayRouteConfigurationTest: 3
    GatewayAuthFilterTest: 6

    frontend/packages/api-client
    Test Files  2 passed (2)
    Tests       10 passed (10)

    frontend/apps/hosted-checkout
    vue-tsc --noEmit && vite build 通过

CheckoutApiTest 使用本机随机端口的 HttpServer 分别模拟 Catalog 与 Payment，
覆盖成功支付、重复支付幂等、过期会话、目录不可用 503、目录非 ACTIVE、
金额来自目录而不是请求，以及已完成会话查询。

## 8. 设计取舍

1. Catalog 用 `active=false` 表达非 ACTIVE，而不是直接返回 409；订阅服务在支付前
   统一返回 409「商品当前不可购买」，展示接口仍可显示商品信息。
2. 过期会话选择 409（`COMMON_CONFLICT`），没有新增 410 错误码；前端按
   `COMMON_CONFLICT` 显示过期状态。
3. 价格不属于指定套餐按 404 处理，与「该套餐下价格不存在」语义一致。
4. 会话 ID 是公开入口，但只返回展示字段；内部标识与支付渠道引用不进入响应。
5. 幂等键由会话派生，重复支付先查已存在意图，再决定创建或确认；已成功的意图跳过确认。
6. 已有支付意图的金额或币种与当前目录价格不一致时返回 409，避免按旧价格完成订阅。
7. 依赖调用失败统一转为 `COMMON_SERVICE_UNAVAILABLE` 与 503，不吞异常也不返回假成功。
8. 前端只展示金额（按币种格式化分）、周期与到期时间，不收集卡号，不显示内部 ID。

## 9. 已知限制

1. 仍未接入真实支付渠道，manual 渠道确认即成功。
2. 目录数据每次实时查询，没有缓存；目录故障时连已完成会话的查询也会失败。
3. 会话过期是读取时判断，不会后台把状态改为 EXPIRED。
4. 价格调整后，已创建但未成功的支付意图会被判定为金额不一致，需要重新发起会话。
5. 支付成功但完成订阅失败时，重试会复用已成功的支付意图；重试前会话仍为 OPEN。
6. 公开接口只依赖不可猜测的会话 UUID，没有额外的人机校验或频率限制。
7. 不做 webhook、通知与发票联动，订阅生效后仅返回订阅 ID 与成功跳转地址。

## 10. 提交说明

    提交说明：feat: 实现托管结账公开流程
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现托管结账公开流程
    4936d7c

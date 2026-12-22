# 接口约定

本文记录网关对外暴露的路径、认证规则与统一响应结构。
服务内部契约以 `@RequestMapping("/internal-api/v1/...")` 为准，不直接对外发布。

## 1. 入口

| 环境 | 地址 |
|---|---|
| 本地 | `http://127.0.0.1:8080` |
| 容器内 | `http://gateway:8080` |

只有网关映射到宿主机；业务服务端口只存在于容器网络。

## 2. 认证

| 路径前缀 | 认证 | 说明 |
|---|---|---|
| `/platform-api/v1/auth/login` | 公开 | 邮箱密码登录，签发访问令牌与刷新令牌 |
| `/platform-api/v1/auth/refresh` | 公开 | 刷新令牌轮换，旧令牌立即失效 |
| `/platform-api/v1/auth/logout` | 公开 | 撤销刷新令牌 |
| `/platform-api/v1/system/environment` | 公开 | 环境信息 |
| `/platform-api/v1/system/services` | 管理员令牌 | 服务状态聚合，不返回实例地址 |
| `/platform-api/v1/system/queues` | 管理员令牌 | 业务队列与死信深度，不返回管理接口凭据 |
| `/platform-api/v1/checkout/**` | 公开 | 托管结账，凭不可猜测的会话 ID 访问 |
| `/admin-api/**` | Bearer 令牌 | 管理后台接口 |
| `/console-api/**` | Bearer 令牌 | 控制台接口前缀，预留给租户侧 |
| `/open-api/**` | API Key | 租户应用开放接口，`X-Api-Key` 或 Bearer |
| `/internal-api/**` | 无网关路由 | 只在容器网络内可达 |

访问令牌为 HS256 JWT，默认 15 分钟；刷新令牌默认 30 天，服务端只保存哈希。
访问令牌放在 `Authorization: Bearer <token>`。
网关校验通过后写入 `X-BareZen-User-Id` 与 `X-BareZen-Roles`，并移除客户端伪造的同名头。

开发环境默认关闭认证，页面会显示「认证已关闭，仅限本地开发」。
非 dev 环境启动时强制要求认证开启、CORS 白名单非空、对外地址不是回环地址，否则网关拒绝启动。

## 3. 路径映射

管理端路由统一把 `/admin-api/v1/<domain>` 重写到 `/internal-api/v1/<domain>`：

| 对外路径 | 目标服务 |
|---|---|
| `/admin-api/v1/tenants/**` | tenant-service |
| `/admin-api/v1/catalog/**` | catalog-service |
| `/admin-api/v1/subscriptions/**` | subscription-service |
| `/admin-api/v1/payments/**` | payment-service |
| `/admin-api/v1/billing/**` | billing-service |
| `/admin-api/v1/usage/**` | usage-service |
| `/admin-api/v1/entitlements/**` | entitlement-service |
| `/admin-api/v1/webhooks/**` | webhook-service |
| `/admin-api/v1/notifications/**` | notification-service |

身份服务的用户与鉴权接口不对管理后台开放，只保留公开登录入口。
身份服务的内部接口（`/internal-api/v1/identity`，仅内网）提供用户、角色、
权限点与角色权限维护，以及用户最近登录记录查询。
登录失败按邮箱锁定：10 分钟内失败 5 次锁定 15 分钟，阈值经
`barezen.identity.login-guard.max-failures`、`window-seconds`、`lock-seconds` 调整。
托管结账路由把 `/platform-api/v1/checkout/**` 重写到订阅服务的 `/internal-api/v1/checkout/**`。
支付成功但买家未返回结账页时，订阅服务每分钟对已过期且未完成的会话做补偿对账：
按会话幂等键查到成功支付后补建订阅，重复执行不会创建第二条订阅。

## 4. 响应结构

成功与失败都使用同一层包装：

```json
{
  "data": { },
  "error": null
}
```

```json
{
  "data": null,
  "error": {
    "code": "COMMON_INVALID_ARGUMENT",
    "message": "请求参数不合法",
    "traceId": "5fac5fa77f31e112e9b78654342edbf5",
    "timestamp": "2026-11-27T18:57:34.490660124Z",
    "details": { "email": "邮箱格式不正确" }
  }
}
```

`details` 只包含字段名与安全提示，不返回堆栈、SQL 或内部标识。

## 5. 状态码

| 状态码 | 错误码 | 场景 |
|---|---|---|
| 400 | `COMMON_INVALID_ARGUMENT` | 参数缺失、格式错误、业务规则不允许 |
| 401 | `COMMON_UNAUTHORIZED` | 缺少令牌、令牌无效或已过期 |
| 403 | `COMMON_FORBIDDEN` | 已认证但没有权限 |
| 404 | `COMMON_NOT_FOUND` | 资源不存在，或路径不存在 |
| 405 | `COMMON_METHOD_NOT_ALLOWED` | 路径存在但不支持该方法 |
| 409 | `COMMON_CONFLICT` | 唯一键冲突、状态不允许当前操作 |
| 415 | `COMMON_UNSUPPORTED_MEDIA_TYPE` | 请求体不是 JSON |
| 429 | `COMMON_TOO_MANY_REQUESTS` | 开放 API 超出应用限流，响应带 `Retry-After: 60` |
| 500 | `COMMON_INTERNAL_ERROR` | 未预期错误，响应不包含内部细节 |
| 503 | `COMMON_SERVICE_UNAVAILABLE` | 依赖服务不可用 |

## 6. 接口清单

### 平台

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/platform-api/v1/auth/login` | 登录，返回访问令牌与刷新令牌 |
| POST | `/platform-api/v1/auth/refresh` | 刷新令牌轮换 |
| POST | `/platform-api/v1/auth/logout` | 撤销刷新令牌 |
| POST | `/platform-api/v1/auth/register` | 公开注册，创建待验证用户并发送验证邮件 |
| POST | `/platform-api/v1/auth/verify-email` | 消费验证令牌并激活用户 |
| GET | `/platform-api/v1/system/environment` | 环境名称、API 基址、文档地址 |
| GET | `/platform-api/v1/system/services` | 各服务健康状态 |
| GET | `/platform-api/v1/system/queues` | 队列名、消息数、消费者数与死信标记 |

### 租户

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin-api/v1/tenants` | 创建租户 |
| GET | `/admin-api/v1/tenants` | 租户列表 |
| GET | `/admin-api/v1/tenants/stats` | 平台租户统计（`total`、`active`） |
| GET | `/admin-api/v1/tenants/{id}` | 租户详情 |
| GET | `/admin-api/v1/tenants?slug=` | 按 slug 查询 |
| POST | `/admin-api/v1/tenants/{id}/members` | 添加成员 |
| GET | `/admin-api/v1/tenants/{id}/members` | 成员列表 |
| PATCH | `/admin-api/v1/tenants/{id}/members/{memberId}/role` | 调整成员角色 |
| DELETE | `/admin-api/v1/tenants/{id}/members/{memberId}` | 移除成员 |
| POST | `/admin-api/v1/tenants/{id}/applications` | 创建开发者应用 |
| POST | `/admin-api/v1/tenants/{id}/applications/{applicationId}/rotate-key` | 轮换 API Key |
| POST | `/admin-api/v1/tenants/{id}/applications/{applicationId}/disable` | 停用应用 |
| GET | `/admin-api/v1/tenants/{id}/applications/{applicationId}/audit` | 应用操作审计 |
| GET | `/admin-api/v1/tenants/{id}/applications` | 应用列表 |

### 产品目录

目录按租户隔离，所有目录接口都必须带 `tenantId` 查询参数；跨租户访问按资源
不存在处理。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin-api/v1/catalog/products?tenantId=` | 创建产品 |
| GET | `/admin-api/v1/catalog/products?tenantId=` | 产品列表 |
| GET | `/admin-api/v1/catalog/products?tenantId=&code=` | 按编码查询 |
| GET | `/admin-api/v1/catalog/products/{id}?tenantId=` | 产品详情 |
| GET | `/admin-api/v1/catalog/products/{id}/detail?tenantId=` | 产品、套餐与价格 |
| POST | `/admin-api/v1/catalog/products/{id}/plans?tenantId=` | 创建套餐 |
| GET | `/admin-api/v1/catalog/products/{id}/plans?tenantId=` | 套餐列表 |
| POST | `/admin-api/v1/catalog/plans/{planId}/prices?tenantId=` | 创建价格 |
| GET | `/admin-api/v1/catalog/plans/{planId}/prices?tenantId=` | 价格列表 |
| POST | `/admin-api/v1/catalog/plans/{planId}/prices/{priceId}/archive?tenantId=` | 归档价格 |
| GET | `/admin-api/v1/catalog/plans/{planId}/active-price?tenantId=&currency=&type=` | 查询生效价格 |
| GET | `/admin-api/v1/catalog/checkout-detail?tenantId=&planId=&priceId=` | 结账详情 |

平台自身的目录挂在平台保留租户 `00000000-0000-0000-0000-0000000000f1` 下，
与第三方租户共用同一套接口。

### 订阅与结账

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin-api/v1/subscriptions/customers` | 创建客户 |
| GET | `/admin-api/v1/subscriptions/customers/{id}` | 客户详情 |
| GET | `/admin-api/v1/subscriptions/customers?tenantId=&email=` | 按邮箱查询 |
| GET | `/admin-api/v1/subscriptions/tenants/{tenantId}/customers` | 按租户分页列出客户 |
| PUT | `/admin-api/v1/subscriptions/customers/{id}` | 更新客户名称、外部引用与状态 |
| POST | `/admin-api/v1/subscriptions/checkout-sessions` | 创建结账会话 |
| GET | `/admin-api/v1/subscriptions/checkout-sessions/{id}` | 会话详情 |
| POST | `/admin-api/v1/subscriptions/checkout-sessions/{id}/complete` | 完成会话并创建订阅（`trial: true` 时以 TRIALING 创建） |
| GET | `/admin-api/v1/subscriptions/subscriptions/{id}` | 订阅详情 |
| GET | `/admin-api/v1/subscriptions/subscriptions?customerId=` | 客户订阅列表 |
| POST | `/admin-api/v1/subscriptions/subscriptions/{id}/cancel` | 取消订阅 |
| POST | `/admin-api/v1/subscriptions/subscriptions/{id}/resume` | 撤销周期末取消 |
| POST | `/admin-api/v1/subscriptions/subscriptions/{id}/renew` | 续费并顺延周期 |
| POST | `/admin-api/v1/subscriptions/subscriptions/{id}/pause` | 暂停订阅（仅 ACTIVE） |
| POST | `/admin-api/v1/subscriptions/subscriptions/{id}/resume-pause` | 从暂停恢复，周期顺延 |
| POST | `/admin-api/v1/subscriptions/subscriptions/{id}/process-due` | 处理到期订阅（调度器用） |
| POST | `/admin-api/v1/subscriptions/subscriptions/{id}/expire` | 标记过期订阅（调度器用） |
| GET | `/admin-api/v1/subscriptions/tenants/{tenantId}/stats` | 租户客户与订阅统计（`customers`、`activeCustomers`、`subscriptions`、`activeSubscriptions`） |

### 支付

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin-api/v1/payments/intents` | 创建支付意图 |
| GET | `/admin-api/v1/payments/intents/{id}` | 支付详情 |
| GET | `/admin-api/v1/payments/intents?idempotencyKey=&tenantId=` | 按租户与幂等键查询 |
| GET | `/admin-api/v1/payments/intents?customerId=` | 客户支付列表 |
| POST | `/admin-api/v1/payments/intents/{id}/initiate` | 发起渠道支付，返回跳转地址 |
| POST | `/admin-api/v1/payments/intents/{id}/sync` | 查询渠道支付结果 |
| POST | `/admin-api/v1/payments/intents/{id}/confirm` | 确认支付 |
| POST | `/admin-api/v1/payments/intents/{id}/cancel` | 取消待确认的支付意图 |
| POST | `/admin-api/v1/payments/intents/{id}/refunds` | 创建退款，按渠道调用退款接口 |
| GET | `/admin-api/v1/payments/refunds/{id}` | 退款详情 |
| POST | `/admin-api/v1/payments/refunds/{id}/retry` | 重试失败退款 |
| GET | `/admin-api/v1/payments/tenants/{tenantId}/stats` | 租户支付统计（`intents`、`succeeded`） |
| GET | `/admin-api/v1/payments/tenants/{tenantId}/trends?days=` | 近 N 天支付日趋势，按日期与币种补零 |

支付趋势数据点包含 `day`、`currency`、`intentCount`、`succeededCount` 与
`succeededTotal`，同一币种按日期升序。支付意图创建时写入 `expiresAt`（确认窗口 30 分钟）。超过窗口后 `confirm` 与 `initiate`
返回 409，定时任务把过期的待确认意图置为 CANCELED；`cancel` 对已取消的请求幂等返回。
渠道异步回调不受确认窗口限制：渠道已实收，必须入账。

### 账单

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin-api/v1/billing/invoices` | 创建草稿账单 |
| GET | `/admin-api/v1/billing/invoices/{id}` | 账单详情 |
| GET | `/admin-api/v1/billing/invoices?customerId=` | 客户账单 |
| GET | `/admin-api/v1/billing/invoices?number=` | 按编号查询 |
| POST | `/admin-api/v1/billing/invoices/{id}/lines` | 添加明细 |
| DELETE | `/admin-api/v1/billing/invoices/{id}/lines/{lineId}` | 删除明细 |
| POST | `/admin-api/v1/billing/invoices/{id}/finalize` | 定稿并生成编号 |
| POST | `/admin-api/v1/billing/invoices/{id}/mark-paid` | 登记付款 |
| POST | `/admin-api/v1/billing/invoices/{id}/void` | 作废 |
| GET | `/admin-api/v1/billing/tenants/{tenantId}/stats` | 租户账单统计（`invoices`、`paidInvoices`、`paidByCurrency`），金额按币种汇总 |
| GET | `/admin-api/v1/billing/tenants/{tenantId}/trends?days=` | 近 N 天账单日趋势，按日期与币种补零 |

账单趋势数据点包含 `day`、`currency`、`invoiceCount`、`invoicedTotal` 与
`paidTotal`；已收金额不写死币种，作废账单不计入开票金额。

### 用量

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin-api/v1/usage/meters` | 创建计量 |
| GET | `/admin-api/v1/usage/meters` | 计量列表 |
| GET | `/admin-api/v1/usage/meters/{id}` | 计量详情 |
| POST | `/admin-api/v1/usage/events` | 上报用量事件 |
| POST | `/admin-api/v1/usage/events/{id}/void` | 作废用量事件（软作废，聚合排除，可附原因） |
| GET | `/admin-api/v1/usage/events?meterId=&customerId=` | 事件列表 |
| GET | `/admin-api/v1/usage/aggregate?meterId=&customerId=&from=&to=` | 区间聚合 |

### 权益

| 方法 | 路径 | 说明 |
|---|---|---|
权益按租户隔离，所有接口都必须带 `tenantId` 查询参数；跨租户访问按资源不存在处理。

| POST | `/admin-api/v1/entitlements/features?tenantId=` | 创建功能 |
| GET | `/admin-api/v1/entitlements/features?tenantId=` | 功能列表 |
| GET | `/admin-api/v1/entitlements/features/{code}?tenantId=` | 功能详情 |
| POST | `/admin-api/v1/entitlements/plans/{planId}/features?tenantId=` | 套餐绑定功能 |
| GET | `/admin-api/v1/entitlements/plans/{planId}/features?tenantId=` | 套餐功能列表 |
| POST | `/admin-api/v1/entitlements/entitlements/grant?tenantId=` | 授予权益 |
| GET | `/admin-api/v1/entitlements/entitlements?tenantId=&customerId=` | 客户权益 |
| POST | `/admin-api/v1/entitlements/entitlements/check?tenantId=` | 检查配额 |
| POST | `/admin-api/v1/entitlements/entitlements/consume?tenantId=` | 消费配额 |

### Webhook

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin-api/v1/webhooks/endpoints` | 创建端点 |
| GET | `/admin-api/v1/webhooks/endpoints?tenantId=` | 端点列表 |
| POST | `/admin-api/v1/webhooks/endpoints/{id}/disable` | 停用端点 |
| POST | `/admin-api/v1/webhooks/endpoints/{id}/rotate-secret` | 轮换签名密钥，原文只返回一次 |
| POST | `/admin-api/v1/webhooks/deliveries` | 创建投递 |
| GET | `/admin-api/v1/webhooks/deliveries?endpointId=&page=&size=` | 投递列表，支持分页 |
| GET | `/admin-api/v1/webhooks/deliveries/{id}` | 投递详情 |
| POST | `/admin-api/v1/webhooks/deliveries/{id}/retry` | 重试投递 |

### 通知

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin-api/v1/notifications/templates` | 创建模板 |
| GET | `/admin-api/v1/notifications/templates` | 模板列表 |
| GET | `/admin-api/v1/notifications/templates/{code}` | 模板详情 |
| POST | `/admin-api/v1/notifications/messages` | 创建消息 |
| GET | `/admin-api/v1/notifications/messages?tenantId=&page=&size=` | 租户消息列表，支持分页 |
| GET | `/admin-api/v1/notifications/messages/{id}` | 消息详情 |
| POST | `/admin-api/v1/notifications/messages/{id}/send` | 发送消息 |

### 开放 API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/open-api/v1/me` | 返回当前租户与应用 ID |
| POST | `/open-api/v1/customers` | 在当前租户下创建客户，邮箱重复返回 409 |
| POST | `/open-api/v1/checkout/sessions` | 在当前租户下创建结账会话 |
| POST | `/open-api/v1/usage/records` | 在当前租户下上报用量事件 |
| GET | `/open-api/v1/customers/{id}` | 查询当前租户客户 |
| GET | `/open-api/v1/subscriptions?customerId=` | 查询当前租户客户订阅 |
| GET | `/open-api/v1/usage/aggregate` | 查询当前租户用量聚合 |
| GET | `/open-api/v1/invoices?customerId=` | 查询当前租户账单 |
| GET | `/open-api/v1/entitlements?customerId=` | 查询当前租户权益 |

写接口的租户一律来自 API Key 上下文，请求体不接受 `tenantId`；客户与计量项
必须属于当前租户。创建结账会话时客户不匹配返回 404，停用客户返回 409。
用量上报按 `(meterId, idempotencyKey)` 去重，重复上报返回同一事件。

开放 API 使用应用 API Key 与请求签名。创建应用和轮换 Key 时返回一次
`apiKey` 与 `apiSecret` 明文，之后只显示 `apiKeyPrefix`。

新应用的每次请求必须携带：

| 请求头 | 说明 |
|---|---|
| `X-Api-Key` | 应用 API Key |
| `X-BareZen-Timestamp` | Unix 秒，只接受前后 300 秒 |
| `X-BareZen-Nonce` | 8 到 64 位字母、数字、下划线或连字符，同一应用 600 秒内只能用一次 |
| `X-BareZen-Signature` | 64 位小写十六进制 HMAC-SHA-256 签名 |

签名串为五行，使用换行分隔：

```text
METHOD
PATH（含原始查询串）
TIMESTAMP
NONCE
SHA256(BODY) 的十六进制
```

签名值：

```text
hex(HMAC-SHA-256(apiSecret, 签名串))
```

请求体上限 1 MB；空请求体使用空串的 SHA-256。签名缺失、格式错误、时间戳
过期、Nonce 重放或摘要不匹配统一返回 401。旧应用没有 `apiSecret` 时仍只按
API Key 认证；轮换 Key 后自动要求签名。

签名示例（GET，无请求体）：

```bash
TS=$(date +%s)
NONCE="nonce123456789"
EMPTY=e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855
CANON=$(printf 'GET\n/open-api/v1/me\n%s\n%s\n%s' "$TS" "$NONCE" "$EMPTY")
SIG=$(printf '%s' "$CANON" | openssl dgst -sha256 -hmac "$SECRET" -hex \
  | sed 's/^.*= //')
curl -H "X-Api-Key: $API_KEY" \
  -H "X-BareZen-Timestamp: $TS" \
  -H "X-BareZen-Nonce: $NONCE" \
  -H "X-BareZen-Signature: $SIG" \
  http://127.0.0.1:8080/open-api/v1/me
```

开放 API 列表接口支持 `page`、`size`，响应头返回 `X-Total-Count`、`X-Page`、`X-Page-Size`。

开放 API 的 Key 校验调用租户服务：Key 不存在返回 401；租户服务 403、5xx、
超时或连接失败返回 503（`COMMON_SERVICE_UNAVAILABLE`），与无效 Key 区分，
避免下游抖动被静默折叠成全部接口未认证。网关生产启动要求 `barezen.security.internal-token`。
签名校验在网关完成，Nonce 去重与开放 API 限流优先使用 `BAREZEN_REDIS_URL`
指定的共享 Redis；未配置或 Redis 故障时退回单实例内存实现，故障期间仅保证单实例配额。

用量聚合的归属校验：计量项不存在或不属于当前租户时返回 404。
两种情况返回同一种「资源不存在」，`details` 同时包含 `meterId` 与 `customerId`，
调用方无法据此判断其他租户对象是否存在。聚合查询按当前租户的计量项过滤，
客户在当前租户下没有任何用量时返回 `{"total":0,"eventCount":0}`，不返回 404。
权益接口只返回周期尚未结束的有效权益，按周期起点倒序。

### 托管结账

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/platform-api/v1/checkout/sessions/{id}` | 结账会话公开视图 |
| POST | `/platform-api/v1/checkout/sessions/{id}/pay` | 发起或完成支付；渠道支付返回 PENDING 与跳转地址 |
| POST | `/platform-api/v1/payments/callbacks/alipay` | 支付宝异步通知 |
| POST | `/platform-api/v1/payments/callbacks/wechat` | 微信支付异步通知 |
| POST | `/platform-api/v1/payments/callbacks/stripe` | Stripe Webhook |

## 7. 错误处理约定

1. 业务错误使用统一异常与错误码，不返回自定义裸 JSON。
2. 依赖服务失败映射为 503，并保留可读消息；不把上游堆栈透传。
3. 已分页的列表接口支持 `page`（从 0 开始）与 `size`（默认 20，最大 100），响应头返回
   `X-Total-Count`、`X-Page`、`X-Page-Size`；非法参数会被归零或截断，不返回 500。
   覆盖范围：开放 API 全部列表，管理端租户、租户应用、产品、套餐、价格、订阅、支付、
   账单、计量项、用量事件、权益、通知模板、通知消息、Webhook 投递。
   **未分页**（传 `page`/`size` 会被忽略，返回全量且无响应头）：租户成员
   `GET /admin-api/v1/tenants/{id}/members`、应用审计
   `GET /admin-api/v1/tenants/{id}/applications/{appId}/audit`、产品特性
   `GET /admin-api/v1/entitlements/features` 与套餐特性
   `GET /admin-api/v1/entitlements/plans/{planId}/features`，以及各明细聚合端点。
4. 业务响应带 `traceId`，与日志中的链路标识一致；网关自身生成的 401/404/503
   在未建立链路时 `traceId` 为 null。
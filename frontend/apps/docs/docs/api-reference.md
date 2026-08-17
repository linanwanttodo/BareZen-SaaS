# 平台 API 参考

OpenAPI 描述文件位于 `frontend/apps/docs/openapi/platform-api.yaml`，
由独立的 Scalar 查看器使用本地依赖渲染，不加载远程 CDN。

<a href="/reference/index.html" target="_blank" rel="noopener">在交互式查看器中打开</a>

完整的管理端接口清单与路径映射见仓库根目录 `docs/API.md`。

## 公开端点

### POST /platform-api/v1/auth/login

使用邮箱与密码登录，成功返回访问令牌与刷新令牌；邮箱不存在与密码错误统一返回 401。

### POST /platform-api/v1/auth/register

公开注册。请求体为邮箱、显示名称与密码（8 到 72 位，同时包含字母和数字）。
成功只表示请求已受理，响应文案固定为「如果邮箱可用，验证邮件已发送」，
不透露邮箱是否已存在。验证通过前登录返回 401。

### POST /platform-api/v1/auth/verify-email

消费验证令牌。令牌 24 小时有效、一次性消费；过期、已使用或格式错误返回 400。
验证成功后用户状态变为 ACTIVE，可以正常登录。

### POST /platform-api/v1/auth/refresh

用刷新令牌换取新的访问令牌与刷新令牌，旧刷新令牌立即失效。无效或过期的刷新令牌返回 401。

### POST /platform-api/v1/auth/logout

撤销刷新令牌。令牌不存在或已撤销同样返回成功，便于客户端安全重试。

### GET /platform-api/v1/system/services

返回网关自身与 10 个业务服务的状态聚合。

响应只包含服务名、`UP` / `DOWN` / `UNKNOWN` 状态和检查时间；
不包含注册中心实例 IP、端口、实例 ID 或元数据。

访问控制：dev 环境开放；其他环境需要访问令牌中的 `ADMIN` 角色，
未携带令牌时由网关返回 401。

### GET /platform-api/v1/system/environment

返回当前环境与入口地址：

```json
{
  "data": {
    "environment": "dev",
    "apiBase": "http://127.0.0.1:8080",
    "docsUrl": "http://127.0.0.1:5176"
  },
  "error": null
}
```

### GET /platform-api/v1/checkout/sessions/{id}

返回托管结账会话的公开视图：商品名、套餐名、金额、币种、计费周期、到期时间、
买家邮箱与跳转地址。不返回租户、客户、套餐或价格的内部标识。

### POST /platform-api/v1/checkout/sessions/{id}/pay

完成支付并创建订阅。金额与币种由服务端从目录读取，客户端只可提交可选的渠道引用。
重复调用返回首次创建的订阅；依赖服务不可用时返回 503。

## 开放 API

第三方服务端使用应用 API Key 与请求签名访问 `/open-api/v1`。创建应用时返回
一次 API Key 与签名密钥，之后只显示前缀。每个请求必须携带：

| 请求头 | 说明 |
|---|---|
| `X-Api-Key` | 应用 API Key |
| `X-BareZen-Timestamp` | Unix 秒，只接受前后 300 秒 |
| `X-BareZen-Nonce` | 8 到 64 位字母、数字、下划线或连字符，同一应用 600 秒内只能用一次 |
| `X-BareZen-Signature` | 64 位小写十六进制 HMAC-SHA-256 签名 |

签名串为五行：`METHOD`、`PATH`（含原始查询串）、`TIMESTAMP`、`NONCE`、
`SHA256(BODY)` 的十六进制，使用签名密钥做 HMAC-SHA-256。

可用端点：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/open-api/v1/me` | 当前租户与应用 ID |
| POST | `/open-api/v1/customers` | 创建客户 |
| POST | `/open-api/v1/checkout/sessions` | 创建结账会话 |
| POST | `/open-api/v1/usage/records` | 上报用量 |
| GET | `/open-api/v1/customers/{id}` | 查询客户 |
| GET | `/open-api/v1/subscriptions?customerId=` | 查询客户订阅 |
| GET | `/open-api/v1/usage/aggregate` | 查询用量聚合 |
| GET | `/open-api/v1/invoices?customerId=` | 查询账单 |
| GET | `/open-api/v1/entitlements?customerId=` | 查询权益 |

租户一律来自 API Key 上下文，请求体不接受租户标识；客户与计量项必须属于
当前租户，否则返回 404。用量上报按 `(meterId, idempotencyKey)` 去重。

## 管理端

产品、套餐、价格、租户、订阅、支付、账单、用量、权益、Webhook 与通知接口
统一使用 `/admin-api/v1/<domain>` 前缀，需要 `Authorization: Bearer <token>`。
网关会把路径重写到对应服务的内部接口，服务端口不对外发布。

目录与权益接口按租户隔离，必须带 `tenantId` 查询参数。平台自身使用的目录
挂在平台保留租户 `00000000-0000-0000-0000-0000000000f1` 下。

## 统一响应结构

JSON API 使用统一包装：

```json
{
  "data": {},
  "error": null
}
```

错误结构包含 `code`、`message`、`traceId`、`timestamp`、`details`。
网关自身产生的 404、下游不可用等错误同样使用该结构。

## 错误码

| 错误码 | 含义 |
|---|---|
| COMMON_INVALID_ARGUMENT | 请求参数不合法 |
| COMMON_METHOD_NOT_ALLOWED | 请求方法不被支持 |
| COMMON_UNSUPPORTED_MEDIA_TYPE | 请求内容类型不被支持 |
| COMMON_NOT_FOUND | 资源不存在 |
| COMMON_CONFLICT | 资源状态冲突 |
| COMMON_UNAUTHORIZED | 未认证或认证已失效 |
| COMMON_FORBIDDEN | 没有访问权限 |
| COMMON_INTERNAL_ERROR | 服务器内部错误 |
| COMMON_SERVICE_UNAVAILABLE | 依赖服务暂时不可用 |
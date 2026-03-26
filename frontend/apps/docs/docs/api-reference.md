# 平台 API 参考

OpenAPI 描述文件位于 `frontend/apps/docs/openapi/platform-api.yaml`，
由独立的 Scalar 查看器使用本地依赖渲染，不加载远程 CDN。

<a href="/reference/index.html" target="_blank" rel="noopener">在交互式查看器中打开</a>

完整的管理端接口清单与路径映射见仓库根目录 `docs/API.md`。

## 公开端点

### POST /platform-api/v1/auth/login

使用邮箱与密码登录，成功返回访问令牌与刷新令牌；邮箱不存在与密码错误统一返回 401。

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

## 管理端

产品、套餐、价格、租户、订阅、支付、账单、用量、权益、Webhook 与通知接口
统一使用 `/admin-api/v1/<domain>` 前缀，需要 `Authorization: Bearer <token>`。
网关会把路径重写到对应服务的内部接口，服务端口不对外发布。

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
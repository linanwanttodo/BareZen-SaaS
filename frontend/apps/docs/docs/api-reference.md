# 平台 API 参考

OpenAPI 描述文件位于 `frontend/apps/docs/openapi/platform-api.yaml`，
由独立的 Scalar 查看器使用本地依赖渲染，不加载远程 CDN。

<a href="/reference/index.html" target="_blank" rel="noopener">在交互式查看器中打开</a>

## 已实现的端点

### POST /platform-api/v1/auth/login

使用邮箱与密码登录，成功返回 Bearer 令牌；邮箱不存在与密码错误统一返回 401。

### GET /platform-api/v1/system/services

返回网关自身与 10 个业务服务的状态聚合。

响应只包含服务名、`UP` / `DOWN` / `UNKNOWN` 状态和检查时间；
不包含注册中心实例 IP、端口、实例 ID 或元数据。

访问控制：dev 环境开放；非 dev 环境在管理员认证实现前默认拒绝（403）。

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

## 统一响应结构

JSON API 使用统一包装：

```json
{
  "data": {},
  "error": null
}
```

错误结构包含 `code`、`message`、`traceId`、`timestamp`、`details`。

## 错误码

| 错误码 | 含义 |
|---|---|
| COMMON_INVALID_ARGUMENT | 请求参数不合法 |
| COMMON_NOT_FOUND | 资源不存在 |
| COMMON_CONFLICT | 资源状态冲突 |
| COMMON_UNAUTHORIZED | 未认证或认证已失效 |
| COMMON_FORBIDDEN | 没有访问权限 |
| COMMON_INTERNAL_ERROR | 服务器内部错误 |

## 未开放的 API

业务 API（产品、订阅、支付、账单、用量、权益、Webhook）尚未实现，
本文档不做描述。OpenAPI 文件只包含已存在的端点。
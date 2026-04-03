# 第 42 步：开发者应用管理界面

本步把租户服务已有的开发者应用接口接入管理后台：选择租户后可以查看应用列表、
创建应用并查看客户端 ID。

## 1. 本步目标

1. 租户列表新增「开发者应用」操作，打开对应租户的应用面板。
2. 应用面板展示名称、客户端 ID、状态与创建时间。
3. 支持创建应用，创建成功后自动刷新列表。
4. 接口失败时显示可读错误，不伪造数据。
5. 共享类型与 API 客户端补齐应用契约。

## 2. 非目标

1. 不展示应用密钥，租户服务当前只返回客户端 ID。
2. 不实现应用停用、轮换密钥与回调地址配置。
3. 不在开发者门户重复租户管理。

## 3. 前置条件

1. 已完成第 41 步。
2. 租户服务已实现 `/admin-api/v1/tenants/{id}/applications`。

## 4. 新增或修改的文件

    frontend/packages/shared-types/src/index.ts          ApplicationView
    frontend/packages/api-client/src/index.ts           查询与创建应用
    frontend/apps/admin-console/src/pages/TenantsPage.vue  应用面板
    frontend/apps/developer-portal/src/pages/WorkspacePage.vue  文案对齐

## 5. 接口

    GET  /admin-api/v1/tenants/{tenantId}/applications
    POST /admin-api/v1/tenants/{tenantId}/applications

创建请求：

```json
{ "name": "移动端应用" }
```

响应只包含 `id`、`tenantId`、`name`、`clientId`、`status`、`createdAt`。

## 6. 执行命令

    cd frontend
    pnpm --filter @barezen/admin-console build
    pnpm test:e2e

## 7. 预期输出

管理后台构建通过，导航仍为 11 个真实页面；Playwright 用例通过。

手工验证：

1. 打开「租户」页面。
2. 在任意租户行点击「开发者应用」。
3. 创建应用后列表出现新记录，客户端 ID 以 `app_` 开头。

## 8. 设计取舍

1. 应用作为租户详情的一部分，不新增独立导航，避免页面数量膨胀。
2. 创建后立即重新拉取，保证客户端 ID 与服务端一致。
3. 客户端 ID 使用等宽字体并允许换行，长 ID 不撑破表格。
4. 移动端沿用现有表格折叠样式。

## 9. 已知限制

1. 不展示或轮换应用密钥。
2. 不支持按应用维度查看订阅、用量与账单。
3. 开发者门户没有登录态，仍只展示环境与文档入口。

## 对应提交

    feat: 添加开发者应用管理界面
    c23bb76

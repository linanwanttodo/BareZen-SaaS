# 第 118 步：文档站补充快速开始与开放 API

第 117 步之后三个前端应用已统一风格，但文档站只有概览、架构与 API 参考三页，
且 API 参考缺注册与验证端点、没有开放 API 的签名说明。第三方开发者按文档
无法跑通接入流程。本步补齐文档内容。

## 1. 快速开始页

新增 `/quickstart`，按七步串起完整接入链路：

1. 启动本地基础设施与四个前端应用。
2. 注册开发者账号并完成邮箱验证。
3. 创建应用，保存一次性返回的 API Key 与签名密钥。
4. 创建产品、套餐与价格。
5. 用签名请求创建结账会话，给出可直接运行的 bash 片段。
6. 打开托管结账完成支付。
7. 在管理后台核对订阅、账单、权益与 Webhook 投递。

页尾列出三个高频问题：开放 API 401、结账会话无效、登录 401。

## 2. API 参考补充

1. 新增 `POST /platform-api/v1/auth/register` 与
   `POST /platform-api/v1/auth/verify-email` 的说明。
2. 新增「开放 API」章节：签名请求头、五行签名串、九个可用端点、
   租户来自 API Key 上下文、用量幂等规则。
3. 管理端章节补充：目录与权益接口按租户隔离、平台保留租户 ID。

## 3. OpenAPI 描述

`openapi/platform-api.yaml` 增加注册与验证两个路径及对应 schema，
Scalar 交互式查看器可以直接调试这两个端点。

## 4. 导航

顶部导航与侧栏都加入「快速开始」，位置在概览之后。

## 5. 文件

    frontend/apps/docs/docs/quickstart.md
    frontend/apps/docs/docs/api-reference.md
    frontend/apps/docs/openapi/platform-api.yaml
    frontend/apps/docs/.vitepress/config.mts

## 6. 验证

    cd frontend
    pnpm --filter @barezen/docs build
    pnpm --filter @barezen/docs dev

结果：构建成功；`/` 与 `/quickstart` 均返回 200，快速开始页标题与目录正常渲染。

## 7. 已知限制

1. OpenAPI 仍只描述平台端点；管理端与开放 API 以 Markdown 表格描述。
2. 未提供 SDK 示例代码，只有 curl。
3. 文档站未做深色模式。

## 对应提交

| 提交 | 说明 |
|---|---|
| 594850f | docs: 文档站补充快速开始与开放 API 说明 |
| （本教程提交） | docs: 补充文档站教程 |
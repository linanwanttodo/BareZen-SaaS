# 第 67 步：Webhook 投递列表分页

本步为管理端 Webhook 投递记录增加数据库分页与页面翻页。

## 1. 本步目标

1. 投递列表支持 `page`、`size`。
2. 使用数据库分页，默认 20，最大 100。
3. 返回 `X-Total-Count`、`X-Page`、`X-Page-Size`。
4. 管理后台切换端点时重置到第一页。
5. 页面提供上一页/下一页，首末页按钮禁用。
6. 增加分页响应头测试。

## 2. 非目标

1. 不实现排序与筛选。
2. 不实现跳页。
3. 不实现实时刷新。
4. 其他管理端列表仍待分页。

## 3. 接口

    GET /admin-api/v1/webhooks/deliveries?endpointId=...&page=0&size=20

响应头：

    X-Total-Count: 2
    X-Page: 0
    X-Page-Size: 20

## 4. 新增或修改的文件

    backend/services/barezen-webhook-service/
    ├── src/main/java/.../delivery/WebhookDeliveryRepository.java
    ├── src/main/java/.../service/WebhookService.java
    ├── src/main/java/.../web/InternalWebhookController.java
    └── src/test/java/.../WebhookApiTest.java

    frontend/
    ├── packages/api-client/src/index.ts
    └── apps/admin-console/src/pages/WebhooksPage.vue

## 5. 处理流程

1. 校验端点存在。
2. 计算安全页码与页大小。
3. 数据库分页查询投递记录。
4. 写入分页响应头。
5. 管理端选择端点时从第 0 页加载，翻页重新请求。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-webhook-service -am test

    cd frontend
    pnpm --filter @barezen/admin-console build
    pnpm test:e2e

## 7. 预期输出

Webhook 模块 24 个测试通过；全量 `./mvnw verify` 为 BUILD SUCCESS；
管理后台构建与 Playwright 冒烟通过。

新增断言：

- 两条投递时 `X-Total-Count=2`。
- `size=1` 时当前页一条且 `X-Page-Size=1`。

## 8. 手工验证

1. 为一个端点创建两条以上投递。
2. 打开端点详情，列表显示第一页。
3. 点击下一页，列表刷新，页码变化。
4. 第一页上一页禁用，末页下一页禁用。

## 9. 设计取舍

1. 数据库分页，避免全量加载。
2. 元数据放响应头，响应体保持数组。
3. 切换端点重置页码，避免页码越界。
4. 自动重试与手动重试逻辑不受分页影响。

## 10. 已知限制

1. 没有排序与筛选。
2. 没有总数与页码跳转输入。
3. 其他管理端列表仍为固定上限。
4. 分页与自动重试并发时列表可能短暂滞后。

## 11. 对应提交

    feat: Webhook 投递列表分页
    545a1f3

# 第 66 步：通知管理列表分页

本步把管理端通知消息列表改为数据库分页，并在页面增加上一页/下一页。

## 1. 本步目标

1. 通知消息列表支持 `page`、`size`。
2. 使用数据库分页，不再固定取 200 条。
3. 响应头返回 `X-Total-Count`、`X-Page`、`X-Page-Size`。
4. 默认 `page=0`、`size=20`，最大 100。
5. 管理后台通知页增加分页控件。
6. 补充接口测试，验证总数与分页大小。

## 2. 非目标

1. 不实现排序参数。
2. 不实现跳页输入。
3. 不实现游标分页。
4. 其他管理端列表暂未分页。

## 3. 接口变化

    GET /admin-api/v1/notifications/messages
        ?tenantId=...&page=0&size=20

响应头：

    X-Total-Count: 2
    X-Page: 0
    X-Page-Size: 20

响应体保持 `data` 为当前页数组。

## 4. 新增或修改的文件

    backend/services/barezen-notification-service/
    ├── src/main/java/.../message/NotificationMessageRepository.java
    ├── src/main/java/.../service/NotificationService.java
    ├── src/main/java/.../web/InternalNotificationController.java
    └── src/test/java/.../NotificationApiTest.java

    frontend/
    ├── packages/api-client/src/index.ts
    └── apps/admin-console/src/pages/NotificationsPage.vue

## 5. 处理流程

1. 校验租户 ID。
2. 计算安全页码与页大小。
3. 使用 Spring Data `Pageable` 查询。
4. 写入分页响应头并返回当前页数据。
5. 管理端加载消息时携带页码，切换页重新加载。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-notification-service -am test

    cd frontend
    pnpm --filter @barezen/admin-console build
    pnpm test:e2e

## 7. 预期输出

通知模块 34 个测试通过；全量 `./mvnw verify` 为 BUILD SUCCESS；
管理后台构建与 Playwright 冒烟通过。

新增断言：

- 列表返回 `X-Total-Count=2`。
- `size=1` 时第一页与第二页各一条。
- `X-Page-Size=1`。

## 8. 手工验证

1. 为一个租户创建两条以上消息。
2. 通知页点击下一页，列表刷新。
3. 第一页时上一页按钮禁用。
4. 最后一页时下一页按钮禁用。

## 9. 设计取舍

1. 使用数据库分页，避免固定 200 条上限。
2. 响应头承载元数据，响应体结构不变。
3. 页面只对消息分页，模板数量少不分页。
4. 页大小上限 100。

## 10. 已知限制

1. 仅通知消息列表完成分页。
2. 没有总数展示以外的跳页能力。
3. 没有排序与筛选。
4. 其他管理端列表仍为固定上限。

## 11. 对应提交

    feat: 通知管理列表分页
    141d681

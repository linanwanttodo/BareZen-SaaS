# 第 158 步：OpenAPI 契约与实现对齐

上线审计 P1（配置与运维第 6 条）：`platform-api.yaml` 与实际实现漂移。

## 1. 修复

1. `/system/services` 权限描述改为 PLATFORM_ADMIN + PLATFORM.SYSTEM.READ
   （此前误写 ADMIN）；
2. `PayCheckoutRequest` 增加 `provider`；
3. `CheckoutPayResult` 增加 `provider` 与可空 `clientPayload`；
4. 新增 `/system/queues` 路径与 `QueueDepth` 组件（消息数、消费者数、死信标记、
   检查时间与 available）。

## 2. 验证

YAML 解析通过；文档站 reference 构建在 CI 中验证。

## 3. 文件

    frontend/apps/docs/openapi/platform-api.yaml

## 4. 对应提交

- docs: 校对开放 API 契约
- docs: 补充契约对齐说明

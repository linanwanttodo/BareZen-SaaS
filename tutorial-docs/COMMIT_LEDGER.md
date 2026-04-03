# 提交记录

骨架步骤一个提交，业务步骤通常拆成服务实现、网关开放、前端页面三次提交，
因此提交总数多于步骤数。提交说明使用简体中文，完整历史用 `git log --oneline` 查看。

| 步骤 | 教程文件 | 提交说明 | 状态 |
|---|---|---|---|
| 00 | 00-baseline.md | chore: 提交仓库初始基线 | 已提交 |
| 01 | 01-maven-foundation.md | build: 建立 Maven 聚合与版本基线 | 已提交 |
| 02 | 02-contracts.md | feat: 添加 API 与事件契约 | 已提交 |
| 03 | 03-web-and-test.md | feat: 添加统一 Web 基础设施 | 已提交 |
| 04 | 04-security-observability.md | feat: 添加安全与可观测性基础 | 已提交 |
| 05 | 05-messaging.md | feat: 添加消息基础与拓扑验证 | 已提交 |
| 06 | 06-infrastructure.md | build: 添加本地基础设施与数据库初始化 | 已提交 |
| 07 | 07-gateway.md | feat: 添加网关骨架与安全边界 | 已提交 |
| 08 | 08-identity-service-skeleton.md | feat: 添加身份服务骨架 | 已提交 |
| 09 | 09-tenant-service-skeleton.md | feat: 添加租户服务骨架 | 已提交 |
| 10 | 10-catalog-service-skeleton.md | feat: 添加目录服务骨架 | 已提交 |
| 11 | 11-subscription-service-skeleton.md | feat: 添加订阅服务骨架 | 已提交 |
| 12 | 12-payment-service-skeleton.md | feat: 添加支付服务骨架 | 已提交 |
| 13 | 13-billing-service-skeleton.md | feat: 添加账单服务骨架 | 已提交 |
| 14 | 14-usage-service-skeleton.md | feat: 添加用量服务骨架 | 已提交 |
| 15 | 15-entitlement-service-skeleton.md | feat: 添加权益服务骨架 | 已提交 |
| 16 | 16-webhook-service-skeleton.md | feat: 添加 Webhook 服务骨架 | 已提交 |
| 17 | 17-notification-service-skeleton.md | feat: 添加通知服务骨架 | 已提交 |
| 18 | 18-frontend-workspace.md | build: 添加前端工作区与共享包 | 已提交 |
| 19 | 19-admin-console-skeleton.md | feat: 添加管理后台骨架 | 已提交 |
| 20 | 20-developer-portal-skeleton.md | feat: 添加开发者门户骨架 | 已提交 |
| 21 | 21-hosted-checkout-skeleton.md | feat: 添加托管结账骨架 | 已提交 |
| 22 | 22-docs-skeleton.md | docs: 添加文档站与 OpenAPI | 已提交 |
| 23 | 23-integration-and-acceptance.md | chore: 完成全量集成与验收 | 已提交 |
| 24 | 24-identity-auth.md | feat: 实现身份注册登录与 JWT | 已提交 |
| 25 | 25-tenant-business.md | feat: 实现租户与开发者应用业务 | 已提交 |
| 26 | 26-catalog-business.md | feat: 实现产品目录业务 | 已提交 |
| 27 | 27-subscription-business.md | feat: 实现订阅与结账会话业务 | 已提交 |
| 28 | 28-payment-business.md | feat: 实现支付意图与退款业务 | 已提交 |
| 29 | 29-billing-business.md | feat: 实现账单与明细业务 | 已提交 |
| 30 | 30-usage-business.md | feat: 实现用量计量业务 | 已提交 |
| 31 | 31-entitlement-business.md | feat: 实现功能与配额业务 | 已提交 |
| 32 | 32-webhook-business.md | feat: 实现 Webhook 端点与投递 | 已提交 |
| 33 | 33-notification-business.md | feat: 实现通知模板与消息业务 | 已提交 |
| 34 | 34-hosted-checkout.md | feat: 实现托管结账公开流程 | 已提交 |
| 35 | 35-refresh-token-and-roles.md | feat: 实现刷新令牌与角色分配 | 已提交 |
| 36 | 36-concurrency-hardening.md | fix: 加固并发控制与边界处理 | 已提交 |
| 37 | 37-webhook-event-consumption.md | feat: 消费支付事件并自动投递 Webhook | 已提交 |
| 38 | 38-payment-receipt-notification.md | feat: 消费支付事件并发送回执通知 | 已提交 |
| 39 | 39-subscription-events.md | feat: 发布订阅生命周期事件 | 已提交 |
| 40 | 40-smtp-provider.md | feat: 增加 SMTP 邮件渠道 | 已提交 |
| 41 | 41-subscription-invoice.md | feat: 订阅创建自动生成账单 | 已提交 |
| 42 | 42-tenant-applications.md | feat: 添加开发者应用管理界面 | 已提交 |
| 43 | 43-subscription-welcome.md | feat: 发送订阅欢迎通知 | 已提交 |
| 44 | 44-outbox-events.md | feat: 使用 Outbox 可靠发布事件 | 已提交 |
| 45 | 45-subscription-renewal.md | feat: 实现订阅续费与续费账单 | 已提交 |
| 46 | 46-developer-portal-auth.md | feat: 添加开发者门户登录与应用视图 | 已提交 |
| 47 | 47-auto-entitlements.md | feat: 订阅自动授予权益 | 已提交 |
| 48 | 48-stripe-channel.md | feat: 增加 Stripe 支付渠道 | 已提交 |

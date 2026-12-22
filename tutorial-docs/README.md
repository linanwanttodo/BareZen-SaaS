# BareZen-SaaS 构建记录

本目录记录 BareZen-SaaS 从空目录到完整项目的每一步操作。它不是另一份设计文档，
而是跟随真实提交的复现日志：每一步写清楚做了什么、创建或修改了哪些文件、执行了哪些命令、
预期看到什么输出、怎样验证成功，以及对应哪个 Git 提交。

按编号顺序阅读并执行，可以从零复现整个仓库。

## 1. 约定

1. 一步对应一次提交，提交说明使用简体中文。
2. 每一步只提交本步实际创建或修改的文件。
3. 教程只记录已经跑通、已经提交的内容；验证失败不写成功结论。
4. 需要查看某一步的提交，用 `git log --oneline` 按提交说明定位。
5. 服务类步骤的文件名带 `-skeleton`，表示该步只完成服务骨架，不是完整业务实现。

## 2. 环境要求

| 组件 | 版本 |
|---|---|
| JDK | 21.0.13.1 |
| Maven | 3.9.12（由 Maven Wrapper 固定） |
| Docker | 29.1.3 |
| Docker Compose | 2.40.3 |
| Node.js | 24.15.0 |
| pnpm | 12.21.0 |

构造 Maven 命令前必须显式使用 JDK 21：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 3. 步骤索引

| 步骤 | 记录 | 内容 | 状态 |
|---|---|---|---|
| 00 | [00-baseline.md](00-baseline.md) | 在 IDEA 新建 Java 21 项目并初始化 Git 仓库 | 已提交 |
| 01 | [01-maven-foundation.md](01-maven-foundation.md) | Maven 聚合与版本基线 | 已提交 |
| 02 | [02-contracts.md](02-contracts.md) | API 与事件契约 | 已提交 |
| 03 | [03-web-and-test.md](03-web-and-test.md) | 统一 Web 基础设施 | 已提交 |
| 04 | [04-security-observability.md](04-security-observability.md) | 安全与可观测性基础 | 已提交 |
| 05 | [05-messaging.md](05-messaging.md) | 消息基础与拓扑验证 | 已提交 |
| 06 | [06-infrastructure.md](06-infrastructure.md) | 本地基础设施与数据库初始化 | 已提交 |
| 07 | [07-gateway.md](07-gateway.md) | 网关骨架与安全边界 | 已提交 |
| 08 | [08-identity-service-skeleton.md](08-identity-service-skeleton.md) | 身份服务骨架 | 已提交 |
| 09 | [09-tenant-service-skeleton.md](09-tenant-service-skeleton.md) | 租户服务骨架 | 已提交 |
| 10 | [10-catalog-service-skeleton.md](10-catalog-service-skeleton.md) | 目录服务骨架 | 已提交 |
| 11 | [11-subscription-service-skeleton.md](11-subscription-service-skeleton.md) | 订阅服务骨架 | 已提交 |
| 12 | [12-payment-service-skeleton.md](12-payment-service-skeleton.md) | 支付服务骨架 | 已提交 |
| 13 | [13-billing-service-skeleton.md](13-billing-service-skeleton.md) | 账单服务骨架 | 已提交 |
| 14 | [14-usage-service-skeleton.md](14-usage-service-skeleton.md) | 用量服务骨架 | 已提交 |
| 15 | [15-entitlement-service-skeleton.md](15-entitlement-service-skeleton.md) | 权益服务骨架 | 已提交 |
| 16 | [16-webhook-service-skeleton.md](16-webhook-service-skeleton.md) | Webhook 服务骨架 | 已提交 |
| 17 | [17-notification-service-skeleton.md](17-notification-service-skeleton.md) | 通知服务骨架 | 已提交 |
| 18 | [18-frontend-workspace.md](18-frontend-workspace.md) | 前端工作区与共享包 | 已提交 |
| 19 | [19-admin-console-skeleton.md](19-admin-console-skeleton.md) | 管理后台骨架 | 已提交 |
| 20 | [20-developer-portal-skeleton.md](20-developer-portal-skeleton.md) | 开发者门户骨架 | 已提交 |
| 21 | [21-hosted-checkout-skeleton.md](21-hosted-checkout-skeleton.md) | 托管结账骨架 | 已提交 |
| 22 | [22-docs-skeleton.md](22-docs-skeleton.md) | 文档站与 OpenAPI | 已提交 |
| 23 | [23-integration-and-acceptance.md](23-integration-and-acceptance.md) | 全量集成与验收 | 已提交 |
| 24 | [24-identity-auth.md](24-identity-auth.md) | 身份注册登录与 JWT | 已提交 |
| 25 | [25-tenant-business.md](25-tenant-business.md) | 租户与开发者应用 | 已提交 |
| 26 | [26-catalog-business.md](26-catalog-business.md) | 产品、套餐与价格 | 已提交 |
| 27 | [27-subscription-business.md](27-subscription-business.md) | 客户、结账会话与订阅 | 已提交 |
| 28 | [28-payment-business.md](28-payment-business.md) | 支付意图与退款 | 已提交 |
| 29 | [29-billing-business.md](29-billing-business.md) | 账单与明细 | 已提交 |
| 30 | [30-usage-business.md](30-usage-business.md) | 用量计量 | 已提交 |
| 31 | [31-entitlement-business.md](31-entitlement-business.md) | 功能与配额 | 已提交 |
| 32 | [32-webhook-business.md](32-webhook-business.md) | Webhook 端点与投递 | 已提交 |
| 33 | [33-notification-business.md](33-notification-business.md) | 通知模板与消息 | 已提交 |
| 34 | [34-hosted-checkout.md](34-hosted-checkout.md) | 托管结账公开流程 | 已提交 |
| 35 | [35-refresh-token-and-roles.md](35-refresh-token-and-roles.md) | 刷新令牌与角色分配 | 已提交 |
| 36 | [36-concurrency-hardening.md](36-concurrency-hardening.md) | 并发控制与边界加固 | 已提交 |
| 37 | [37-webhook-event-consumption.md](37-webhook-event-consumption.md) | 事件驱动的 Webhook 投递 | 已提交 |
| 38 | [38-payment-receipt-notification.md](38-payment-receipt-notification.md) | 支付回执通知 | 已提交 |
| 39 | [39-subscription-events.md](39-subscription-events.md) | 订阅生命周期事件 | 已提交 |
| 40 | [40-smtp-provider.md](40-smtp-provider.md) | SMTP 邮件渠道 | 已提交 |
| 41 | [41-subscription-invoice.md](41-subscription-invoice.md) | 订阅创建自动生成账单 | 已提交 |
| 42 | [42-tenant-applications.md](42-tenant-applications.md) | 开发者应用管理界面 | 已提交 |
| 43 | [43-subscription-welcome.md](43-subscription-welcome.md) | 订阅欢迎通知 | 已提交 |
| 44 | [44-outbox-events.md](44-outbox-events.md) | 事件 Outbox | 已提交 |
| 45 | [45-subscription-renewal.md](45-subscription-renewal.md) | 订阅续费与续费账单 | 已提交 |
| 46 | [46-developer-portal-auth.md](46-developer-portal-auth.md) | 开发者门户登录与应用 | 已提交 |
| 47 | [47-auto-entitlements.md](47-auto-entitlements.md) | 订阅自动授予权益 | 已提交 |
| 48 | [48-stripe-channel.md](48-stripe-channel.md) | Stripe 支付渠道 | 已提交 |
| 49 | [49-payment-channels-checkout.md](49-payment-channels-checkout.md) | 支付宝微信支付与结账渠道 | 已提交 |
| 50 | [50-payment-callbacks.md](50-payment-callbacks.md) | 支付渠道异步回调 | 已提交 |
| 51 | [51-payment-refunds.md](51-payment-refunds.md) | 支付渠道退款 | 已提交 |
| 52 | [52-refund-events.md](52-refund-events.md) | 退款事件与退款回执 | 已提交 |
| 53 | [53-refund-failure.md](53-refund-failure.md) | 退款失败记录与事件 | 已提交 |
| 54 | [54-refund-failure-notification.md](54-refund-failure-notification.md) | 退款失败通知 | 已提交 |
| 55 | [55-refund-retry.md](55-refund-retry.md) | 失败退款重试 | 已提交 |
| 56 | [56-refund-auto-retry.md](56-refund-auto-retry.md) | 失败退款自动重试 | 已提交 |
| 57 | [57-refund-revokes-entitlements.md](57-refund-revokes-entitlements.md) | 全额退款撤销权益 | 已提交 |
| 58 | [58-refund-reverses-invoice.md](58-refund-reverses-invoice.md) | 全额退款冲正账单 | 已提交 |
| 59 | [59-open-api-api-keys.md](59-open-api-api-keys.md) | 开放 API 与租户应用密钥 | 已提交 |
| 60 | [60-open-api-customers.md](60-open-api-customers.md) | 开放客户与订阅查询 | 已提交 |
| 61 | [61-api-key-rotation.md](61-api-key-rotation.md) | 应用密钥轮换与停用 | 已提交 |
| 62 | [62-open-api-usage-billing-entitlements.md](62-open-api-usage-billing-entitlements.md) | 开放用量账单权益查询 | 已提交 |
| 63 | [63-open-api-rate-limit.md](63-open-api-rate-limit.md) | 开放 API 调用限流 | 已提交 |
| 64 | [64-open-api-pagination.md](64-open-api-pagination.md) | 开放接口分页 | 已提交 |
| 65 | [65-application-audit.md](65-application-audit.md) | 应用操作审计 | 已提交 |
| 66 | [66-admin-notification-pagination.md](66-admin-notification-pagination.md) | 通知管理列表分页 | 已提交 |
| 67 | [67-admin-webhook-pagination.md](67-admin-webhook-pagination.md) | Webhook 投递列表分页 | 已提交 |
| 68 | [68-admin-list-pagination.md](68-admin-list-pagination.md) | 管理端列表分页 | 已提交 |
| 69 | [69-gateway-profile-and-cors.md](69-gateway-profile-and-cors.md) | 网关生产环境判定与跨域配置修正 | 已提交 |
| 70 | [70-payment-callback-validation.md](70-payment-callback-validation.md) | 支付回调金额校验与手工渠道限制 | 已提交 |
| 71 | [71-checkout-return-and-session.md](71-checkout-return-and-session.md) | 结账回跳与前端会话状态修正 | 已提交 |
| 72 | [72-manual-ack-and-publisher-confirm.md](72-manual-ack-and-publisher-confirm.md) | 消费手动确认与发布确认 | 已提交 |
| 73 | [73-billing-and-confirmation.md](73-billing-and-confirmation.md) | 账单明细返回与破坏性操作确认 | 已提交 |
| 74 | [74-secrets-out-of-repo.md](74-secrets-out-of-repo.md) | 基础设施口令外置 | 已提交 |
| 75 | [75-identity-rbac-lockout.md](75-identity-rbac-lockout.md) | 权限点、角色权限与登录锁定 | 已提交 |
| 76 | [76-review-followups.md](76-review-followups.md) | 复核发现修复（支付币种、续期竞态、轮询上限） | 已提交 |
| 77 | [77-permission-enforcement.md](77-permission-enforcement.md) | JWT 携带权限点与网关强制校验 | 已提交 |
| 78 | [78-service-permission-annotations.md](78-service-permission-annotations.md) | 内部接口按权限点校验 | 已提交 |
| 79 | [79-price-version-history.md](79-price-version-history.md) | 价格支持版本历史 | 已提交 |
| 80 | [80-subscription-lifecycle-and-interceptor-fix.md](80-subscription-lifecycle-and-interceptor-fix.md) | 订阅试用暂停过期与权限拦截器注册修复 | 已提交 |
| 81 | [81-usage-event-void.md](81-usage-event-void.md) | 用量事件作废与聚合修正 | 已提交 |
| 82 | [82-permission-gaps-and-billing-correctness.md](82-permission-gaps-and-billing-correctness.md) | 权限补齐、内部服务鉴权与试用出账修正 | 已提交 |
| 83 | [83-admin-auth-and-interaction-fixes.md](83-admin-auth-and-interaction-fixes.md) | 管理端登录态、轮询与界面一致性修复 | 已提交 |
| 84 | [84-renewal-webhook-entitlement-fixes.md](84-renewal-webhook-entitlement-fixes.md) | 续费价格、Webhook 重放与权益生命周期修正 | 已提交 |
| 85 | [85-gateway-auth-entitlement-isolation.md](85-gateway-auth-entitlement-isolation.md) | 网关鉴权与权益按订阅隔离 | 已提交 |
| 86 | [86-entitlement-grant-ui.md](86-entitlement-grant-ui.md) | 管理端权益授权表单 | 已提交 |
| 87 | [87-customer-management.md](87-customer-management.md) | 客户列表、更新与停用 | 已提交 |
| 88 | [88-notification-template-rendering.md](88-notification-template-rendering.md) | 通知模板变量渲染 | 已提交 |
| 89 | [89-partial-refund-remaining.md](89-partial-refund-remaining.md) | 部分退款与已退金额 | 已提交 |
| 90 | [90-webhook-secret-rotation.md](90-webhook-secret-rotation.md) | Webhook 签名密钥轮换 | 已提交 |
| 91 | [91-tenant-members-ui.md](91-tenant-members-ui.md) | 租户成员管理界面 | 已提交 |
| 92 | [92-observability-alerts-dashboard.md](92-observability-alerts-dashboard.md) | 告警规则与 Grafana 仪表盘 | 已提交 |
| 93 | [93-refund-consistency-and-concurrency.md](93-refund-consistency-and-concurrency.md) | 退款一致性、停用客户与并发修复 | 已提交 |
| 94 | [94-unified-amount-formatting.md](94-unified-amount-formatting.md) | 统一前端金额与时间格式化 | 已提交 |
| 95 | [95-launch-blockers-fixes.md](95-launch-blockers-fixes.md) | 上线体检阻断项修复 | 已提交 |
| 96 | [96-launch-followups.md](96-launch-followups.md) | 体检跟进项修复 | 已提交 |
| 97 | [97-reliability-and-session-races.md](97-reliability-and-session-races.md) | 通知可靠性、实付金额与前端会话竞态 | 已提交 |
| 98 | [98-refund-state-machine.md](98-refund-state-machine.md) | 退款状态机与渠道对账 | 已提交 |
| 99 | [99-production-readiness.md](99-production-readiness.md) | 生产就绪加固与死信重放 | 已提交 |
| 100 | [100-tenant-member-lifecycle.md](100-tenant-member-lifecycle.md) | 租户成员生命周期与跨服务地址 | 已提交 |
| 101 | [101-launch-audit-medium-fixes.md](101-launch-audit-medium-fixes.md) | 上线体检遗留中危项修复 | 已提交 |
| 102 | [102-launch-audit-p0-fixes.md](102-launch-audit-p0-fixes.md) | 上线阻断项（P0）修复 | 已提交 |
| 103 | [103-launch-audit-p1-fixes.md](103-launch-audit-p1-fixes.md) | 上线体检 P1 项与验证补充 | 已提交 |
| 104 | [104-pre-launch-audit-fixes.md](104-pre-launch-audit-fixes.md) | 上线前变更审计修复 | 已提交 |
| 105 | [105-network-boundary-hardening.md](105-network-boundary-hardening.md) | 网络边界加固 | 已提交 |
| 106 | [106-full-system-audit-fixes.md](106-full-system-audit-fixes.md) | 全系统审计修复 | 已提交 |
| 107 | [107-go-live-hardening.md](107-go-live-hardening.md) | 上线前最后三项加固 | 已提交 |
| 108 | [108-open-api-signature.md](108-open-api-signature.md) | 开放 API 请求签名与密钥 | 已提交 |
| 109 | [109-open-api-write-paths.md](109-open-api-write-paths.md) | 开放 API 客户、结账与用量写路径 | 已提交 |
| 110 | [110-developer-registration.md](110-developer-registration.md) | 开发者注册与邮箱验证 | 已提交 |
| 111 | [111-launch-hardening.md](111-launch-hardening.md) | 限流分桶、幂等键与迁移覆盖加固 | 已提交 |
| 112 | [112-catalog-tenant-isolation.md](112-catalog-tenant-isolation.md) | 目录按租户隔离 | 已提交 |
| 113 | [113-entitlement-tenant-isolation.md](113-entitlement-tenant-isolation.md) | 权益按租户隔离 | 已提交 |
| 114 | [114-portal-and-dashboard.md](114-portal-and-dashboard.md) | 门户注册、业务页面与仪表盘指标 | 已提交 |
| 115 | [115-admin-users-and-ops-hardening.md](115-admin-users-and-ops-hardening.md) | 管理台用户页与运维加固 | 已提交 |
| 116 | [116-console-ui-rework.md](116-console-ui-rework.md) | 管理台界面按控制台分层重做 | 已提交 |
| 117 | [117-portal-checkout-style.md](117-portal-checkout-style.md) | 门户与结账页统一控制台风格 | 已提交 |
| 118 | [118-docs-quickstart.md](118-docs-quickstart.md) | 文档站补充快速开始与开放 API | 已提交 |
| 119 | [119-dead-code-cleanup.md](119-dead-code-cleanup.md) | 清理遗留死代码与过期注释 | 已提交 |
| 120 | [120-open-api-paging.md](120-open-api-paging.md) | 开放 API 列表改用数据库分页 | 已提交 |
| 121 | [121-tenant-scoped-authorization.md](121-tenant-scoped-authorization.md) | 租户级授权校验 | 已提交 |
| 122 | [122-queue-depth-visibility.md](122-queue-depth-visibility.md) | 队列与死信深度可见性 | 已提交 |
| 123 | [123-dashboard-trends.md](123-dashboard-trends.md) | 仪表盘近 14 天业务趋势 | 已提交 |
| 124 | [124-redis-shared-limits.md](124-redis-shared-limits.md) | 网关共享限流与 nonce 去重 | 已提交 |
| 125 | [125-admin-shell-rework.md](125-admin-shell-rework.md) | 管理台外壳重构与移动端修复 | 已提交 |
| 126 | [126-checkout-tenant-id.md](126-checkout-tenant-id.md) | 托管结账支付补齐租户参数 | 已提交 |
| 127 | [127-renewal-payment-claim.md](127-renewal-payment-claim.md) | 续费支付意图原子占用 | 已提交 |
| 128 | [128-checkout-paid-completion.md](128-checkout-paid-completion.md) | 内部完成结账必须验证支付 | 已提交 |
| 129 | [129-entitlement-partial-index.md](129-entitlement-partial-index.md) | 权益唯一索引改为手工维度部分索引 | 已提交 |
| 130 | [130-refund-subscription-only.md](130-refund-subscription-only.md) | 退款缺少订阅归属时不再全量撤销 | 已提交 |
| 131 | [131-refund-and-reference-indexes.md](131-refund-and-reference-indexes.md) | 退款单号与渠道引用唯一索引 | 已提交 |
| 132 | [132-payment-expiry-reconciliation.md](132-payment-expiry-reconciliation.md) | 过期回收前主动向渠道对账 | 已提交 |
| 133 | [133-refund-unknown-replay.md](133-refund-unknown-replay.md) | 结果未知的退款不再重放渠道请求 | 已提交 |
| 134 | [134-overdue-renewal-anchor.md](134-overdue-renewal-anchor.md) | 逾期续费同步计费锚点 | 已提交 |
| 135 | [135-wechat-notify-timestamp.md](135-wechat-notify-timestamp.md) | 微信支付通知校验时间戳窗口 | 已提交 |
| 136 | [136-outbox-capped-backoff.md](136-outbox-capped-backoff.md) | Outbox 失败改为最长间隔重试 | 已提交 |
| 137 | [137-cors-and-verify-secret.md](137-cors-and-verify-secret.md) | CORS 允许 PATCH 且 verify 不再返回密钥 | 已提交 |
| 138 | [138-preregistration-hijack.md](138-preregistration-hijack.md) | 待验证账号以最后一次注册为准 | 已提交 |
| 139 | [139-system-endpoint-auth.md](139-system-endpoint-auth.md) | 系统端点用 WebFilter 统一鉴权 | 已提交 |
| 140 | [140-tenant-path-scope.md](140-tenant-path-scope.md) | 租户路径变量参与校验 | 已提交 |
| 141 | [141-resource-tenant-guard.md](141-resource-tenant-guard.md) | 按资源归属校验租户 | 已提交 |
| 142 | [142-subscription-resource-guard.md](142-subscription-resource-guard.md) | 客户与订阅按资源归属校验 | 已提交 |
| 143 | [143-grant-tenant-query.md](143-grant-tenant-query.md) | 权益授予要求查询参数与请求体租户一致 | 已提交 |
| 144 | [144-webhook-reserved-ranges.md](144-webhook-reserved-ranges.md) | Webhook 拒绝保留网段与元数据地址 | 已提交 |
| 145 | [145-gateway-non-root.md](145-gateway-non-root.md) | 网关容器改为非 root 运行 | 已提交 |
| 146 | [146-rbac-production-seed.md](146-rbac-production-seed.md) | 生产库自举全部 RBAC 权限 | 已提交 |
| 147 | [147-notification-production-templates.md](147-notification-production-templates.md) | 生产库自举通知模板 | 已提交 |
| 148 | [148-smtp-forced-tls.md](148-smtp-forced-tls.md) | 生产 SMTP 强制 STARTTLS 与证书校验 | 已提交 |
| 149 | [149-prometheus-prod-label.md](149-prometheus-prod-label.md) | 生产 Prometheus 使用 prod 环境标签 | 已提交 |
| 150 | [150-payment-idempotency-keys.md](150-payment-idempotency-keys.md) | 支付与退款幂等键按次生成 | 已提交 |
| 151 | [151-401-refresh-before-logout.md](151-401-refresh-before-logout.md) | 数据请求 401 先续期再登出 | 已提交 |
| 152 | [152-payments-tenant-selector.md](152-payments-tenant-selector.md) | 支付页使用租户与客户选择器 | 已提交 |
| 153 | [153-billing-tenant-selector.md](153-billing-tenant-selector.md) | 账单页使用租户与客户选择器 | 已提交 |
| 154 | [154-notification-failed-retry.md](154-notification-failed-retry.md) | 通知发送失败自动重试 | 已提交 |
| 155 | [155-outbox-metrics.md](155-outbox-metrics.md) | Outbox 投递计数指标 | 已提交 |
| 156 | [156-xff-and-sender.md](156-xff-and-sender.md) | XFF 取可信末跳且生产发件人必填 | 已提交 |
| 157 | [157-nacos-dev-noise.md](157-nacos-dev-noise.md) | 去掉开发栈 Nacos 登录噪声 | 已提交 |
| 158 | [158-openapi-sync.md](158-openapi-sync.md) | OpenAPI 契约与实现对齐 | 已提交 |
| 159 | [159-webhook-retry-backoff.md](159-webhook-retry-backoff.md) | Webhook 重试改为分钟到小时级退避 | 已提交 |
| 160 | [160-subscription-event-ordering.md](160-subscription-event-ordering.md) | 订阅事件按时间收敛，迟到事件丢弃 | 已提交 |
| 161 | [161-billing-event-ordering.md](161-billing-event-ordering.md) | 账单消费同样按事件时间收敛 | 已提交 |
| 162 | [162-status-all-instances.md](162-status-all-instances.md) | 服务状态聚合覆盖全部实例 | 已提交 |
| 163 | [163-migration-portability.md](163-migration-portability.md) | RBAC 迁移可移植写法并同步测试 | 已提交 |
| 164 | [164-traceparent-propagation.md](164-traceparent-propagation.md) | 服务间透传 traceparent | 已提交 |
| 165 | [165-throwable-redaction.md](165-throwable-redaction.md) | 异常堆栈同样脱敏 | 已提交 |
| 166 | [166-nonce-fallback.md](166-nonce-fallback.md) | Redis 故障时 nonce 退回内存去重 | 已提交 |
| 167 | [167-cny-aggregates.md](167-cny-aggregates.md) | 仪表盘金额聚合限定 CNY | 已提交 |
| 168 | [168-load-baseline.md](168-load-baseline.md) | 网关压测基线 | 已提交 |
| 169 | [169-trace-shared-client.md](169-trace-shared-client.md) | traceparent 透传抽成公共组件 | 已提交 |
| 170 | [170-redis-rate-limit-lua.md](170-redis-rate-limit-lua.md) | Redis 限流计数改为原子脚本 | 已提交 |
| 171 | [171-event-cursor-transaction.md](171-event-cursor-transaction.md) | 订阅事件游标与业务处理同事务 | 已提交 |
| 172 | [172-scheduling-pool.md](172-scheduling-pool.md) | 业务服务配置独立调度线程池 | 已提交 |
| 173 | [173-task-lock-flyway.md](173-task-lock-flyway.md) | 任务锁表迁入 Flyway 并上报故障 | 已提交 |
| 174 | [174-task-lock-renewal.md](174-task-lock-renewal.md) | 定时任务锁执行期间续租 | 已提交 |
| 175 | [175-checkout-reconcile-cursor.md](175-checkout-reconcile-cursor.md) | 结账对账改为游标分页并关闭超窗弃单 | 已提交 |
| 176 | [176-disabled-customer-and-trial-resume.md](176-disabled-customer-and-trial-resume.md) | 停用客户禁止续费并允许试用订阅恢复 | 已提交 |
| 177 | [177-refund-tenant-idempotency.md](177-refund-tenant-idempotency.md) | 退款幂等键改为租户内唯一 | 已提交 |
| 178 | [178-entitlement-consume-selection.md](178-entitlement-consume-selection.md) | 权益扣减明确订阅选择规则 | 已提交 |
| 179 | [179-invoice-counter-race.md](179-invoice-counter-race.md) | 账单编号计数器并发初始化冲突 | 已提交 |
| 180 | [180-gateway-throwable-redaction.md](180-gateway-throwable-redaction.md) | 网关日志异常堆栈同样脱敏 | 已提交 |
| 181 | [181-membership-client-trace.md](181-membership-client-trace.md) | 租户成员校验客户端透传 traceparent | 已提交 |
| 182 | [182-tenant-member-role-auth.md](182-tenant-member-role-auth.md) | 租户成员管理校验调用者角色 | 已提交 |
| 183 | [183-redis-integration-tests.md](183-redis-integration-tests.md) | Redis 限流脚本参数并补真实 Redis 测试 | 已提交 |
| 184 | [184-ci-supply-chain.md](184-ci-supply-chain.md) | 依赖漏洞扫描改为阻断并审计前端依赖 | 已提交 |
| 185 | [185-migration-postgres-its.md](185-migration-postgres-its.md) | 账单支付订阅补 PostgreSQL 迁移集成测试 | 已提交 |
| 186 | [186-refund-concurrency-it.md](186-refund-concurrency-it.md) | 退款预占补 PostgreSQL 并发集成测试 | 已提交 |
| 187 | [187-billing-finalize-concurrency-it.md](187-billing-finalize-concurrency-it.md) | 账单定稿补 PostgreSQL 并发集成测试 | 已提交 |
| 188 | [188-outbox-claim-concurrency-it.md](188-outbox-claim-concurrency-it.md) | Outbox 认领补 PostgreSQL 并发集成测试 | 已提交 |
| 189 | [189-outbox-backlog-metrics-alerts.md](189-outbox-backlog-metrics-alerts.md) | Outbox 增加积压与最老未发布年龄指标告警 | 已提交 |
| 190 | [190-webhook-exhausted-metrics-replay.md](190-webhook-exhausted-metrics-replay.md) | Webhook 耗尽投递增加指标告警与自动重放 | 已提交 |
| 191 | [191-notification-dlq-replay.md](191-notification-dlq-replay.md) | 通知死信队列自动重放并增加积压告警 | 已提交 |
| 192 | [192-frontend-multitab-refresh.md](192-frontend-multitab-refresh.md) | 前端多标签页续期协调并更新 401 重试令牌 | 已提交 |
| 193 | [193-frontend-lint-ci.md](193-frontend-lint-ci.md) | 前端接入 ESLint 并纳入持续集成 | 已提交 |
| 194 | [194-tenant-body-scope.md](194-tenant-body-scope.md) | 租户拦截器解析 JSON 请求体 tenantId | 已提交 |
| 195 | [195-payment-tenant-resource-guard.md](195-payment-tenant-resource-guard.md) | 支付意图与退款按资源归属校验租户 | 已提交 |
| 196 | [196-subscription-payment-reference.md](196-subscription-payment-reference.md) | 订阅侧全局占用支付引用防止重复使用 | 已提交 |
| 197 | [197-gateway-rate-limit-fallback.md](197-gateway-rate-limit-fallback.md) | Redis 限流故障时退回内存限流 | 已提交 |

## 4. 教程结构

每篇教程按同一顺序组织，便于逐步复现：

1. 本步目标与非目标。
2. 前置条件与新增或修改的文件。
3. 接口、数据库或消息拓扑说明。
4. 执行命令与预期输出。
5. 设计取舍与已知限制。
6. 对应提交：提交说明与短哈希。

教程末尾的「对应提交」与 [COMMIT_LEDGER.md](COMMIT_LEDGER.md) 的提交列一致。
业务步骤可能还有网关、前端等配套提交，台账开头已说明。

## 5. 提交记录

每个步骤对应一个提交，代码与教程文档一并提交，不再单独拆出文档提交。
提交说明使用简体中文。查询提交历史：

```bash
git log --oneline
git log -1 --format='%H %s'
```

[COMMIT_LEDGER.md](COMMIT_LEDGER.md) 列出每一步的教程文件、提交说明和状态。

## 6. 业务实现

业务步骤从第 24 步开始，与骨架步骤放在同一目录：Identity、Tenant、Catalog、Subscription、
Payment、Billing、Usage、Entitlement、Webhook、Notification，以及托管结账公开流程。
每个业务步骤包含接口契约、数据库迁移、规则、测试与验收命令，可以按编号连续复现。

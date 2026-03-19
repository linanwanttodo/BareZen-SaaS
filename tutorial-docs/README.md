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

## 4. 提交记录

每一步一个提交，提交说明使用简体中文。查询提交历史：

```bash
git log --oneline
git log -1 --format='%H %s'
```

[COMMIT_LEDGER.md](COMMIT_LEDGER.md) 列出每一步的教程文件、提交说明和状态。

## 5. 业务实现

本目录只覆盖基础骨架。业务功能（Identity、Tenant、Catalog、Subscription、Payment、Billing、
Usage、Entitlement、Webhook、Notification）的实现记录放在 `tutorial-docs/business/`，
在骨架完成后按业务顺序单独编写，不并入骨架步骤。

<div align="center">

# BareZen-SaaS

<img src="assets/brand/logo-wide.png" alt="BareZen-SaaS" width="100%"/>

[![CI](https://github.com/linanwanttodo/BareZen-SaaS/actions/workflows/ci.yml/badge.svg)](https://github.com/linanwanttodo/BareZen-SaaS/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://github.com/linanwanttodo/BareZen-SaaS/blob/master/pom.xml)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0.x-6DB33F.svg)](https://spring.io/projects/spring-boot)
[![Vue](https://img.shields.io/badge/Vue-3-42B883.svg)](https://vuejs.org/)

[English](README-en.md) | 简体中文

</div>


-------

BareZen-SaaS 是一个面向 SaaS 开发者的订阅、计费、支付、账单、用量与权益管理平台。
它把第三方 SaaS 产品需要的订阅基础设施集中起来：产品与套餐、价格、客户、结账会话、订阅生命周期、
支付、账单、用量计量与聚合、权益与配额、Webhook 事件和通知。

设计理念是「极简、模块化、可组合」：每个业务领域由独立服务负责，服务之间只通过 HTTP 契约和事件契约协作，
每个服务拥有自己的数据库，不跨服务直接访问数据。

## 当前状态

项目处于**业务主体完成**阶段：工程、网关、10 个服务、四个前端应用、本地基础设施与可观测性基线已就绪；
身份服务已实现用户、角色、密码登录、访问令牌与刷新令牌；租户服务已实现租户、成员与开发者应用；
目录服务已实现产品、套餐与价格；订阅服务已实现客户、结账会话、订阅生命周期与托管结账编排；
支付服务已实现支付意图、确认与退款，并接入 Stripe、支付宝与微信支付渠道；账单服务已实现草稿、明细、finalize、付款登记与订阅自动出账；
用量服务已实现计量、事件与区间聚合；权益服务已实现功能、套餐绑定、授权与消费；
Webhook 服务已实现端点、签名投递、重试与事件消费；通知服务已实现模板、消息、日志与 SMTP 渠道。
管理后台已接入租户、目录、订阅、支付、账单、用量、权益、Webhook、通知与开发者应用页面；
开发者门户支持登录、租户选择与应用查看。所有页面只调用真实接口，不以假数据冒充已完成。

## 技术栈

| 层 | 技术 |
|---|---|
| 语言 | Java 21、TypeScript、SQL |
| 构建 | Maven（Wrapper 固定 3.9.12）、pnpm |
| 框架 | Spring Boot 4.0.x、Spring Cloud 2025.1.x、Spring Cloud Alibaba 2025.1.x |
| 服务治理 | Nacos 3.1.x（注册与配置） |
| 网关 | Spring Cloud Gateway |
| 数据 | PostgreSQL 16、Flyway |
| 消息 | RabbitMQ 4.x |
| 可观测性 | Micrometer、Prometheus、Grafana、结构化日志 |
| 前端 | Vue 3、Vue Router、Vite、TypeScript、VitePress、Scalar |

具体版本与兼容性依据见 [docs/TECH_STACK.md](docs/TECH_STACK.md)。界面样式由共享设计 Token 统一管理，不依赖额外组件库。

## 架构概览

```text
四个前端应用 -> barezen-gateway -> 10 个独立业务服务 -> 各自的 PostgreSQL 逻辑库
                        |                    |
                   Nacos 服务发现         RabbitMQ 事件
```

业务服务：identity、tenant、catalog、subscription、payment、billing、usage、entitlement、
webhook、notification。

## 仓库结构

```text
backend/          Maven 聚合、BOM、Parent、公共模块、契约、网关、业务服务
frontend/         pnpm Workspace、四个前端应用与共享包
infrastructure/   Docker Compose、数据库初始化、Nacos、RabbitMQ、Prometheus、Grafana、OTel
docs/             架构、数据库、API、事件、安全、部署等正式文档
tutorial-docs/    从 0 到 1 的构建记录，跟随每次提交
scripts/          本地启动、停止、构建脚本
```

## 从 0 复现

[tutorial-docs/](tutorial-docs/README.md) 按时间顺序记录仓库的每一次操作与提交：
做了什么、创建了哪些文件、执行了什么命令、预期输出、如何验证、对应哪个提交。
按编号顺序阅读即可从空目录复现整个项目。

## 本地开发账号

开发账号来自 `identity_db` 的种子；catalog、subscription、tenant、usage、entitlement、notification
也各自有 dev 种子数据。生产配置不加载任何 `db/seed` 目录。

```text
邮箱：admin@barezen.local
密码：BzDev#2026
```

首次启动后通过网关登录：`POST /platform-api/v1/auth/login`。

## 文档

- [架构说明](docs/ARCHITECTURE.md)
- [接口约定](docs/API.md)
- [领域事件](docs/EVENTS.md)
- [数据库](docs/DATABASE.md)
- [安全说明](docs/SECURITY.md)
- [部署](docs/DEPLOYMENT.md)
- [技术栈与兼容性基线](docs/TECH_STACK.md)
- [贡献指南](CONTRIBUTING.md)
- [变更记录](CHANGELOG.md)
- [构建记录](tutorial-docs/README.md)

## 许可证

本项目以 [MIT License](LICENSE) 发布。

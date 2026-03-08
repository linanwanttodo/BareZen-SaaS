# 架构

BareZen-SaaS 采用微服务架构：一个 API 网关加十个独立业务服务。

## 服务清单

| 服务 | 职责 |
|---|---|
| barezen-gateway | 统一入口、显式路由、CORS、Trace 边界、服务状态聚合 |
| barezen-identity-service | 平台身份与权限（骨架） |
| barezen-tenant-service | 租户与开发者应用（骨架） |
| barezen-catalog-service | 产品、套餐与价格（骨架） |
| barezen-subscription-service | 客户、结账会话与订阅生命周期（骨架） |
| barezen-payment-service | 支付、退款与渠道适配（骨架，已接入 RabbitMQ） |
| barezen-billing-service | 账单与账单明细（骨架） |
| barezen-usage-service | 用量采集与聚合（骨架） |
| barezen-entitlement-service | 权益与配额（骨架） |
| barezen-webhook-service | 事件投递（骨架） |
| barezen-notification-service | 通知（骨架，已接入 RabbitMQ） |

## API 前缀

```text
/platform-api/v1   平台状态与环境信息（已实现）
/open-api/v1       面向外部开发者的 API（业务阶段）
/admin-api/v1      平台管理 API（业务阶段）
/console-api/v1    租户控制台 API（业务阶段）
/internal-api/v1   服务内部 API，不经过网关
```

## 当前状态

项目处于基础骨架阶段：工程、网关、服务骨架、四个前端应用与本地基础设施已就绪。
业务功能尚未实现，本文档不描述未存在的接口。

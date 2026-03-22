# 架构

BareZen-SaaS 采用微服务架构：一个 API 网关加十个独立业务服务。

## 服务清单

| 服务 | 职责 |
|---|---|
| barezen-gateway | 统一入口、显式路由、CORS、Trace 边界、令牌校验、服务状态聚合 |
| barezen-identity-service | 用户、角色、密码登录、访问令牌与刷新令牌 |
| barezen-tenant-service | 租户、成员与开发者应用 |
| barezen-catalog-service | 产品、套餐与价格 |
| barezen-subscription-service | 客户、结账会话、订阅生命周期与托管结账编排 |
| barezen-payment-service | 支付意图、确认、退款与支付事件发布 |
| barezen-billing-service | 账单、明细、编号分配与付款登记 |
| barezen-usage-service | 计量项、用量事件与区间聚合 |
| barezen-entitlement-service | 功能、套餐绑定、授权与配额扣减 |
| barezen-webhook-service | 端点、签名投递、重试与自动补偿 |
| barezen-notification-service | 模板、消息、发送与失败重发 |

每个服务拥有独立数据库，只通过 HTTP 契约与事件契约协作，不跨服务直接读表。

## API 前缀

```text
/platform-api/v1   公开接口：登录、环境、服务状态、托管结账
/admin-api/v1      管理后台接口，需要 Bearer 令牌
/console-api/v1    租户控制台接口前缀，预留给租户侧
/open-api/v1       面向外部开发者的接口前缀
/internal-api/v1   服务内部接口，不经过网关
```

管理端路径在网关重写到各服务的 `/internal-api/v1/<domain>`，内部 API 没有对外路由。

## 认证

1. 登录成功后返回访问令牌与刷新令牌；访问令牌默认 15 分钟，刷新令牌默认 30 天。
2. 刷新时旧令牌立即失效并签发新令牌；登出撤销刷新令牌。
3. 网关校验访问令牌后写入 `X-BareZen-User-Id` 与 `X-BareZen-Roles`，并移除客户端伪造的同名头。
4. 非 dev 环境要求认证开启、CORS 白名单明确且不含通配符、对外地址不是回环地址，否则网关拒绝启动。

## 数据与消息

1. 每个服务用 Flyway 管理自己的 schema；演示种子只在 dev profile 加载。
2. 金额统一使用最小货币单位（分）的整数。
3. 支付成功事件在事务提交后发布到 `barezen.events`，发布失败只记录日志，不回滚支付结果。

## 可观测性

所有服务暴露健康、信息与 Prometheus 指标，管理端口 19090。
Prometheus 抓取 11 个目标，Grafana 预置数据源；日志脱敏密码、令牌与连接串。

## 当前状态

十个业务服务的核心闭环已落地：产品与价格、结账与订阅、支付与退款、账单与付款、
用量与聚合、权益与扣减、Webhook 投递与重试、通知发送。托管结账已从占位页升级为
真实的会话查询与支付流程。
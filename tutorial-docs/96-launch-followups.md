# 第 96 步：体检跟进项修复

上线体检报告在阻断项之外给出 33 条 verified medium。本步处理其中
可直接落地且影响正确性的六组问题。

## 1. 价格生效唯一索引（CS-2）

`V3__price_versions.sql` 只建了普通部分索引，应用层预检在并发下会放过
两条 ACTIVE 价格。新增 `V4__catalog_price_active_unique.sql`：

1. 删除旧的普通部分索引。
2. 重建为 `UNIQUE INDEX ... WHERE status='ACTIVE'`。
3. 服务层 `saveAndFlush` 的唯一键冲突已有捕获，返回 409。

上线前确认现有数据无重复 ACTIVE 价格（本地库已核对为空）。

## 2. 账单删除明细重算（PB-4）

`BillingService.deleteLine` 删除明细后不更新合计，草稿账单金额与剩余明细
不一致。修复：删除后按剩余明细重新累加 `subtotal` 与 `total`；
测试补充合计为 0 的断言。

## 3. 试用结账回查（CS-3）

试用完成事件 detail 为 `checkoutSessionId=...;trial=true`，
而回查按无后缀精确匹配，导致试用会话重复完成返回 409。
修复：事件仓储改为按 detail 前缀查询，新增
`idx_subscription_events_type_detail` 索引；补充试用重复完成测试。

## 4. 权益重放不复活（DC-4）

`grantForSubscription` 曾把同周期的 REVOKED 行重新激活，
退款或取消后重复投递的 created/renewed 事件会让权益复活。
修复：重复事件命中同周期权益行时直接跳过；暂停恢复仍走
`resumeForSubscription` 保留已用配额的专用路径。

## 5. Webhook 补投冲突与租户索引（WN-2/WN-6）

1. `deliverEvent` 的并发补投分支再抛 CONFLICT 时不再穿透整条消息，
   记录告警后跳过该端点。
2. `webhook_endpoints` 增加 `(tenant_id, created_at)` 索引，
   事件消费按租户查询不再全表扫描。

## 6. 门户开发代理与测试（FP-2/FP-3）

1. developer-portal 的 Vite `server.proxy` 与 `preview.proxy` 补充
   `/admin-api`，与管理端一致；此前 dev/preview 工作区必然 404。
2. e2e 对 `/admin-api/v1/tenants/my` 与成员应用接口使用 `page.route`
   返回空列表，使门户冒烟不依赖网关与真实令牌。

## 7. 内部令牌部署说明（CF-2）

部署文档环境变量表补充 `BAREZEN_INTERNAL_TOKEN`：
全部后端服务与网关共享，生产必填，否则服务启动失败。

## 8. 测试

全量 486 个测试通过，前端构建与 e2e 冒烟通过。

## 9. 对应提交

    ea78aca fix: 价格生效唯一、账单删明细重算与试用回查
    c1ff74e fix: 权益重放不复活已撤销行
    df5919f fix: Webhook 补投冲突与租户索引
    6c932d3 fix: 门户开发代理补充管理接口并模拟测试数据
    ae48a6b docs: 补充内部令牌部署说明

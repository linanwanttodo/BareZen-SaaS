# 第 95 步：上线体检阻断项修复

外部上线体检报告给出 14 条 verified high 阻断项。本步修复其中的安全、
资金、事件与数据一致性问题，并补齐两项横向能力。

## 1. 网关路径穿越与伪造头（B-01）

1. `GatewayAuthFilter` 在处理任何请求前检查原始路径：包含 `..`、`%2e`、
   `%2f`、`%5c` 或反斜杠直接返回 400，覆盖公开、管理端与开放 API 全部分支。
2. 统一剥离客户端伪造的 `X-BareZen-User-Id`、`X-BareZen-Roles`、
   `X-BareZen-Permissions`、`X-BareZen-Tenant-Id`、
   `X-BareZen-Application-Id`；缺失分支也补上租户与应用头。
3. 网关测试新增路径穿越、编码穿越与伪造租户头三个用例。

## 2. 刷新令牌原子消费（B-03）

`RefreshTokenRepository.consumeIfActive` 用条件更新：
`revoked_at IS NULL AND expires_at > now` 时置为当前时间，按影响行数判定。
并发刷新只有一个请求成功，另一个返回 401。

## 3. 订阅状态机加锁（B-11）

1. `cancelSubscription` 与 `resumeSubscription` 改用 `findByIdForUpdate`，
   与 pause/renew/processDue/expire 一致。
2. `subscriptions` 增加 `version` 乐观锁列，实体加 `@Version`。

## 4. 权益恢复撤销加锁（B-12）

1. 权益实体增加 `version` 列与 `@Version`。
2. 仓储新增按订阅/客户的悲观锁查询；`RefundRevocationService` 与
   `SubscriptionEntitlementService` 的恢复/撤销都改为加锁读取。
3. 恢复路径复用权益行，保留 `used_value`，避免覆盖并发扣减。

## 5. 通知发送回收（B-13）

1. 消息增加 `sending_started_at`，抢占发送时写入。
2. 回收按 `coalesce(sending_started_at, created_at)` 判定，
   不再把旧消息的在途发送误判为超时。
3. `finishSending` 返回 0 行时记录告警，暴露状态被回收后的结果丢失。

## 6. 发布确认与消费重试（B-09/B-10）

1. `ConfirmedEventPublisher` 在 ack 后检查 `correlation.getReturned()`，
   被退回的事件视为失败，Outbox 不标记已发布。
2. `barezen-common-messaging` 引入 `spring-retry`；billing、entitlement、
   webhook 的监听器配置 3 次指数退避重试，失败后再进死信队列。

## 7. 续费支付校验与幂等（B-06/B-07）

1. 管理端续费改由 `CheckoutService.renewSubscription` 编排：
   `paymentReference` 必须是支付意图 ID，意图必须为 `SUCCEEDED`，
   客户与订阅一致，金额币种与目录当前价格一致。
2. `SubscriptionService` 记录 `last_payment_reference`，同一引用重复续费
   直接返回当前订阅，不再顺延周期。
3. 管理端续费按钮增加提交中禁用，避免双击。

## 8. 支付意图关联与退款精确冲正（B-08）

1. 结账完成后把支付意图关联到订阅（`linkSubscription` 幂等，冲突 409）。
2. 退款成功事件携带 `subscriptionId`。
3. 权益服务按订阅撤销；账单服务按订阅与金额匹配待冲正账单，
   没有订阅归属时才回退到客户与金额启发式匹配。

## 9. 门户按用户所属租户（B-04）

1. 租户服务新增 `GET /internal-api/v1/tenants/my` 与
   `/my/{id}/applications`，从 `X-BareZen-User-Id` 读取调用者，
   只返回其成员关系内的租户与应用；非成员按 404 处理。
2. 开发者门户改用这两个端点，不再依赖全平台 `TENANT.READ` 列表。
3. dev 认证关闭时网关仍尝试解析有效令牌并注入调用者头；
   租户种子补充演示管理员与演示租户的成员关系，便于本地联调。

## 10. 默认口令与启动守卫（B-02）

1. 10 个服务的数据库与 RabbitMQ 口令默认值改为空。
2. 非 dev 启动守卫在存在数据源或 Rabbit 配置时要求对应口令非空，
   缺失直接启动失败。

## 11. Stripe 环境变量文档（B-14）

部署文档改为 `BAREZEN_PAYMENTS_STRIPE_SECRET_KEY` 与
`BAREZEN_PAYMENTS_STRIPE_WEBHOOK_SECRET`，与 `@Value` 松散绑定一致。

## 12. Webhook 逐次投递记录（WN-5）

新增 `webhook_delivery_attempts` 表，每次投递记录次数、成功标志、
响应状态码、错误与时间；接口 `GET /deliveries/{id}/attempts` 可查询。

## 13. 测试

新增或更新：

1. 网关：路径穿越、编码穿越、伪造租户头。
2. 发布确认：ack、nack、returned。
3. 启动守卫：缺少数据库口令、缺少 Rabbit 口令。
4. 订阅：续费支付未成功、金额不匹配、非 UUID 引用、同引用幂等。
5. 权益：恢复保留已用配额、按订阅撤销。
6. 账单：按订阅匹配冲正、部分退款不动账单。
7. 通知：回收按发送开始时间。
8. 租户：按用户列出租户、非成员应用 404。
9. 支付：关联订阅幂等与冲突。
10. Webhook：逐次尝试记录。

全量 484 个测试通过，前端构建与 e2e 冒烟通过。

## 14. 仍待处理

1. B-05 的渠道侧补偿查询（当前已用预登记 + 幂等退款号防重复退款）。
2. DLQ 自动重放工具与告警（当前依赖有限重试与 14 天人工窗口）。
3. 报告中的 medium/low 跟进项（价格唯一索引、试用幂等、删明细重算、
   实付金额入账、开放 API 测试、门户代理等）。

## 15. 对应提交

    6bb2e04 fix: 网关拒绝路径穿越并剥离伪造租户头
    fa4a58e fix: 刷新令牌改为原子条件消费
    6e978b2 fix: 续费校验支付意图并保证同引用幂等
    56f2ce9 feat: 支付意图关联订阅并随退款事件传递
    cc28b24 fix: 权益恢复撤销加锁并按订阅退订
    dcd6934 fix: 退款冲正按订阅精确匹配
    cd53277 fix: 通知发送超时按发送开始时间判定
    6fde5e2 fix: 发布确认检查退回并增加消费重试
    4841b8d feat: 门户按用户所属租户查询
    eb01915 fix: 移除数据库与消息口令默认值并加启动校验
    002bb8d feat: Webhook 记录逐次投递尝试
    e31ba35 docs: 修正 Stripe 环境变量名
    b91d55e fix: 续费提交增加防重
    cfcc6d9 fix: 开发模式传递调用者身份并补充演示成员

# 提交记录

骨架步骤一个提交，业务步骤通常拆成服务实现、网关开放、前端页面三次提交，
因此提交总数多于步骤数。表中「提交说明」列对应步骤的主要提交，后续修复与文档提交
可用 `git log --oneline` 查看。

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
| 49 | 49-payment-channels-checkout.md | feat: 接入支付宝微信支付与结账渠道 | 已提交 |
| 50 | 50-payment-callbacks.md | feat: 支持支付渠道异步回调 | 已提交 |
| 51 | 51-payment-refunds.md | feat: 实现支付渠道退款 | 已提交 |
| 52 | 52-refund-events.md | feat: 发布退款事件并发送回执 | 已提交 |
| 53 | 53-refund-failure.md | feat: 记录退款失败并发布失败事件 | 已提交 |
| 54 | 54-refund-failure-notification.md | feat: 发送退款失败通知 | 已提交 |
| 55 | 55-refund-retry.md | feat: 支持失败退款重试 | 已提交 |
| 56 | 56-refund-auto-retry.md | feat: 自动重试失败退款 | 已提交 |
| 57 | 57-refund-revokes-entitlements.md | feat: 全额退款撤销客户权益 | 已提交 |
| 58 | 58-refund-reverses-invoice.md | feat: 全额退款冲正账单 | 已提交 |
| 59 | 59-open-api-api-keys.md | feat: 开放 API 与租户应用密钥 | 已提交 |
| 60 | 60-open-api-customers.md | feat: 开放客户与订阅查询接口 | 已提交 |
| 61 | 61-api-key-rotation.md | feat: 支持应用密钥轮换与停用 | 已提交 |
| 62 | 62-open-api-usage-billing-entitlements.md | feat: 开放用量账单权益查询 | 已提交 |
| 63 | 63-open-api-rate-limit.md | feat: 开放 API 调用限流 | 已提交 |
| 64 | 64-open-api-pagination.md | feat: 开放接口分页 | 已提交 |
| 65 | 65-application-audit.md | feat: 记录应用操作审计 | 已提交 |
| 66 | 66-admin-notification-pagination.md | feat: 通知管理列表分页 | 已提交 |
| 67 | 67-admin-webhook-pagination.md | feat: Webhook 投递列表分页 | 已提交 |
| 68 | 68-admin-list-pagination.md | feat: 管理端列表分页 | 已提交 |
| 69 | 69-gateway-profile-and-cors.md | fix: 修正网关生产环境判定与跨域配置 | 已提交 |
| 70 | 70-payment-callback-validation.md | fix: 校验支付回调金额并限制手工渠道 | 已提交 |
| 71 | 71-checkout-return-and-session.md | fix: 修正结账回跳与前端会话状态 | 已提交 |
| 72 | 72-manual-ack-and-publisher-confirm.md | feat: 消费手动确认与发布确认 | 已提交 |
| 73 | 73-billing-and-confirmation.md | fix: 账单添加明细返回完整账单 | 已提交 |
| 74 | 74-secrets-out-of-repo.md | feat: 基础设施口令外置到 env 文件 | 已提交 |
| 75 | 75-identity-rbac-lockout.md | feat: 身份服务权限点与登录锁定 | 已提交 |
| 75b | （同 75 教程） | fix: 角色权限关联表补充主键列 | 已提交 |
| 76 | 76-review-followups.md | fix: 回调币种占位与手工渠道默认关闭 | 已提交 |
| 76b | （同 76 教程） | fix: 会话续期去重与轮询上限 | 已提交 |
| 76c | （文档修正） | docs: 修正测试计数与分页范围说明 | 已提交 |
| 77 | 77-permission-enforcement.md | feat: JWT 携带权限点并网关传递 | 已提交 |
| 78 | 78-service-permission-annotations.md | feat: 内部接口按权限点校验 | 已提交 |
| 79 | 79-price-version-history.md | feat: 价格支持版本历史 | 已提交 |
| 80 | 80-subscription-lifecycle-and-interceptor-fix.md | feat: 订阅试用暂停过期状态与测试 | 已提交 |
| 80b | （同 80 教程） | fix: 注册权限拦截器并补充集成测试 | 已提交 |
| 81 | 81-usage-event-void.md | feat: 用量事件支持作废与聚合修正 | 已提交 |
| 82 | 82-permission-gaps-and-billing-correctness.md | fix: 补齐内部接口权限与内部服务鉴权 | 已提交 |
| 82b | （同 82 教程） | fix: 试用订阅不再生成已付账单 | 已提交 |
| 82c | （同 82 教程） | fix: 用量上报并发冲突返回 409 | 已提交 |
| 83 | 83-admin-auth-and-interaction-fixes.md | fix: 管理端登录态与结账轮询修复 | 已提交 |
| 83a | （同 83 教程） | refactor: 统一管理端状态标签与界面细节 | 已提交 |
| 84 | 84-renewal-webhook-entitlement-fixes.md | fix: 续费沿用归档价格 | 已提交 |
| 84b | （同 84 教程） | fix: Webhook 投递耗尽后支持重放 | 已提交 |
| 84c | （同 84 教程） | fix: 权益随订阅暂停取消过期撤销 | 已提交 |
| 85 | 85-gateway-auth-entitlement-isolation.md | fix: 网关剥离内部令牌并携带内部令牌校验 API Key | 已提交 |
| 85b | （同 85 教程） | fix: 生产启动守卫要求内部令牌 | 已提交 |
| 85c | （同 85 教程） | fix: 权益按订阅隔离与暂停恢复保留配额 | 已提交 |
| 85d | （同 85 教程） | fix: 创建事件归档价格补开发票与结账轮询恢复 | 已提交 |
| 85e | （同 85 教程） | fix: Webhook 重放改为条件原子更新 | 已提交 |
| 86 | 86-entitlement-grant-ui.md | feat: 管理端支持手工授予权益 | 已提交 |
| 87 | 87-customer-management.md | feat: 客户支持列表更新与停用 | 已提交 |
| 87b | （同 87 教程） | feat: 管理端新增客户页面 | 已提交 |
| 88 | 88-notification-template-rendering.md | feat: 通知模板支持变量渲染 | 已提交 |
| 89 | 89-partial-refund-remaining.md | feat: 支付视图返回已退金额并支持继续部分退款 | 已提交 |
| 89b | （同 89 教程） | feat: 管理端支持按剩余金额退款 | 已提交 |
| 90 | 90-webhook-secret-rotation.md | feat: Webhook 端点支持签名密钥轮换 | 已提交 |
| 90b | （同 90 教程） | feat: 管理端支持轮换 Webhook 密钥 | 已提交 |
| 91 | 91-tenant-members-ui.md | feat: 管理端支持租户成员管理 | 已提交 |
| 92 | 92-observability-alerts-dashboard.md | feat: 添加 Prometheus 告警规则与 Grafana 概览看板 | 已提交 |
| 93 | 93-refund-consistency-and-concurrency.md | fix: 停用客户不能创建或完成结账 | 已提交 |
| 93b | （同 93 教程） | fix: 退款调用渠道前预登记可重试记录 | 已提交 |
| 93c | （同 93 教程） | fix: 通知模板渲染空值与失败落库 | 已提交 |
| 93d | （同 93 教程） | fix: Webhook 密钥轮换并发冲突返回 409 | 已提交 |
| 93e | （同 93 教程） | fix: 租户页面加载增加竞态保护 | 已提交 |
| 94 | 94-unified-amount-formatting.md | refactor: 统一前端金额与时间格式化 | 已提交 |
| 95 | 95-launch-blockers-fixes.md | fix: 网关拒绝路径穿越并剥离伪造租户头 | 已提交 |
| 95b | （同 95 教程） | fix: 刷新令牌改为原子条件消费 | 已提交 |
| 95c | （同 95 教程） | fix: 续费校验支付意图并保证同引用幂等 | 已提交 |
| 95d | （同 95 教程） | feat: 支付意图关联订阅并随退款事件传递 | 已提交 |
| 95e | （同 95 教程） | fix: 权益恢复撤销加锁并按订阅退订 | 已提交 |
| 95f | （同 95 教程） | fix: 退款冲正按订阅精确匹配 | 已提交 |
| 95g | （同 95 教程） | fix: 通知发送超时按发送开始时间判定 | 已提交 |
| 95h | （同 95 教程） | fix: 发布确认检查退回并增加消费重试 | 已提交 |
| 95i | （同 95 教程） | feat: 门户按用户所属租户查询 | 已提交 |
| 95j | （同 95 教程） | fix: 移除数据库与消息口令默认值并加启动校验 | 已提交 |
| 95k | （同 95 教程） | feat: Webhook 记录逐次投递尝试 | 已提交 |
| 95l | （同 95 教程） | docs: 修正 Stripe 环境变量名 | 已提交 |
| 95m | （同 95 教程） | fix: 续费提交增加防重 | 已提交 |
| 95n | （同 95 教程） | fix: 开发模式传递调用者身份并补充演示成员 | 已提交 |
| 96 | 96-launch-followups.md | fix: 价格生效唯一、账单删明细重算与试用回查 | 已提交 |
| 96b | （同 96 教程） | fix: 权益重放不复活已撤销行 | 已提交 |
| 96c | （同 96 教程） | fix: Webhook 补投冲突与租户索引 | 已提交 |
| 96d | （同 96 教程） | fix: 门户开发代理补充管理接口并模拟测试数据 | 已提交 |
| 96e | （同 96 教程） | docs: 补充内部令牌部署说明 | 已提交 |
| 97 | 97-reliability-and-session-races.md | fix: 通知客户查询故障不再静默丢消息 | 已提交 |
| 97b | （同 97 教程） | fix: 渠道回调按实付金额入账 | 已提交 |
| 97c | （同 97 教程） | fix: 管理端退出与刷新竞态 | 已提交 |
| 97d | （同 97 教程） | fix: 开发者门户刷新改为单飞 | 已提交 |
| 97e | （同 97 教程） | fix: 登录锁定按配置时长生效 | 已提交 |
| 98 | 98-refund-state-machine.md | feat: 退款改为幂等状态机与渠道对账 | 已提交 |
| 98b | （同 98 教程） | feat: 管理端支持全额与部分退款 | 已提交 |
| 98c | （同 98 教程） | test: 补充退款幂等与重试测试 | 已提交 |
| 99 | 99-production-readiness.md | fix: 开放 API 限流前置到验签之前 | 已提交 |
| 99b | （同 99 教程） | fix: Outbox 达到重试上限后停止重扫 | 已提交 |
| 99c | （同 99 教程） | feat: 添加生产编排覆盖与死信重放工具 | 已提交 |
| 99d | （同 99 教程） | chore: 移除未使用的 Redis 与追踪组件 | 已提交 |
| 100 | 100-tenant-member-lifecycle.md | feat: 租户成员支持校验用户、调整角色与移除 | 已提交 |
| 100b | （同 100 教程） | feat: 管理端支持调整成员角色与移除成员 | 已提交 |
| 100c | （同 100 教程） | fix: 补齐容器部署的跨服务调用地址 | 已提交 |
| 100d | （同 100 教程） | docs: 补齐价格归档与结账详情接口 | 已提交 |
| 101 | 101-launch-audit-medium-fixes.md | fix: 内部接口默认拒绝并删除冗余登录端点 | 已提交 |
| 101b | （同 101 教程） | docs: 标注内部登录端点已删除 | 已提交 |
| 101c | （同 101 教程） | chore: 测试夹具移除凭据形态字面量 | 已提交 |
| 101d | （同 101 教程） | feat: 生产环境自举平台管理员角色 | 已提交 |
| 101e | （同 101 教程） | feat: 管理端服务状态页支持权限不足文案 | 已提交 |
| 101f | （同 101 教程） | docs: 说明角色自举迁移与开发种子的分工 | 已提交 |
| 101g | （同 101 教程） | fix: 登录审计记录真实来源地址与客户端 | 已提交 |
| 101h | （同 101 教程） | fix: Webhook 投递前统一校验目标地址 | 已提交 |
| 101i | （同 101 教程） | docs: 记录 Webhook 重绑定风险与运维约束 | 已提交 |
| 101j | （同 101 教程） | fix: Stripe 回调签名改为常量时间比较 | 已提交 |
| 101k | （同 101 教程） | fix: 开放用量聚合恢复零用量契约并修正幂等回放 | 已提交 |
| 101l | （同 101 教程） | docs: 更新开放用量聚合契约说明 | 已提交 |
| 101m | （同 101 教程） | fix: 过期权益不再计入有效集合 | 已提交 |
| 101n | （同 101 教程） | test: 补充内部接口默认拒绝的租户服务用例 | 已提交 |
| 101o | （同 101 教程） | refactor: 事件契约对齐真实生产者 | 已提交 |
| 101p | （同 101 教程） | fix: 账单与权益消费区分幂等冲突与真实失败 | 已提交 |
| 101q | （同 101 教程） | refactor: 死信现场改依赖既有事件头 | 已提交 |
| 101r | （同 101 教程） | test: 补充发布确认与信封编解码测试 | 已提交 |
| 101s | （同 101 教程） | test: 补充支付与订阅事件发布测试 | 已提交 |
| 101t | （同 101 教程） | refactor: 退款成功监听器改用事件类型常量 | 已提交 |
| 102 | 102-launch-audit-p0-fixes.md | fix: 网关补内部令牌校验并区分开放 Key 依赖故障 | 已提交 |
| 102b | （同 102 教程） | docs: 说明开放 API 依赖故障的 503 语义 | 已提交 |
| 102c | （同 102 教程） | fix: 订阅周期改为日历感知推算 | 已提交 |
| 102d | （同 102 教程） | fix: 账单出账统一放行已持有订阅的归档价格 | 已提交 |
| 102e | （同 102 教程） | docs: 澄清归档价格出账语义 | 已提交 |
| 102f | （同 102 教程） | fix: 订阅终止事件缺标识时进死信不做全量撤销 | 已提交 |
| 102g | （同 102 教程） | docs: 强制订阅终止事件必须携带订阅标识 | 已提交 |
| 102h | （同 102 教程） | test: 抽取结账页状态机并补单测 | 已提交 |
| 102i | （同 102 教程） | chore: 移除已测试包的空测试豁免 | 已提交 |
| 102j | （同 102 教程） | test: 结账冒烟改用路由 mock 的确定性断言 | 已提交 |
| 102k | （同 102 教程） | test: 补支付渠道回调与发起同步的集成测试 | 已提交 |
| 103 | 103-launch-audit-p1-fixes.md | fix: 接口客户端路径参数统一编码 | 已提交 |
| 103b | （同 103 教程） | fix: 网关无 profile 且指向外部地址时仍执行生产校验 | 已提交 |
| 103c | （同 103 教程） | fix: 启动脚本检查全部服务构建产物 | 已提交 |
| 103d | （同 103 教程） | fix: 客户列表分页改用响应头总数判定下一页 | 已提交 |
| 103e | （同 103 教程） | fix: 日志脱敏覆盖无引号的键值对 | 已提交 |
| 103f | （同 103 教程） | fix: 4xx 响应在服务端留痕 | 已提交 |
| 103g | （同 103 教程） | test: 网关令牌校验器补直接单测 | 已提交 |
| 103h | （同 103 教程） | test: 开放权益接口补租户隔离与过期边界用例 | 已提交 |
| 103i | （同 103 教程） | fix: 渠道下单报文改用 JSON 序列化转义 | 已提交 |
| 103j | （同 103 教程） | feat: 支付意图增加确认窗口与取消接口 | 已提交 |
| 103k | （同 103 教程） | docs: 补充支付意图确认窗口与取消接口 | 已提交 |
| 103l | （同 103 教程） | test: 补充刷新令牌并发消费用例 | 已提交 |
| 103m | （同 103 教程） | test: 用 Testcontainers 验证身份服务迁移 | 已提交 |
| 104 | 104-pre-launch-audit-fixes.md | fix: 支付过期回收与退款状态校验 | 已提交 |
| 104b | （同 104 教程） | fix: 结账补偿对账与续费日锚点 | 已提交 |
| 104c | （同 104 教程） | fix: 网关生产校验、限流与客户端地址 | 已提交 |
| 104d | （同 104 教程） | fix: 死信重放保留消息头 | 已提交 |
| 104e | （同 104 教程） | fix: 权益回查精度与开放分页排序 | 已提交 |
| 104f | （同 104 教程） | fix: 日志脱敏覆盖多段 Authorization | 已提交 |
| 104g | （同 104 教程） | fix: 前端非统一错误响应按服务不可用处理 | 已提交 |
| 104h | （同 104 教程） | test: 补渠道验签篡改用例 | 已提交 |
| 104i | （同 104 教程） | docs: 修正事件消费约定编号 | 已提交 |
| 105 | 105-network-boundary-hardening.md | fix: 网关受信代理与 Webhook 建连校验 | 已提交 |
| 106 | 106-full-system-audit-fixes.md | fix: 生产 compose 注入网关地址并转发支付配置 | 已提交 |
| 106b | （同 106 教程） | fix: 退款与续费的重复使用防护 | 已提交 |
| 106c | （同 106 教程） | fix: 试用订阅周期末取消生效 | 已提交 |
| 106d | （同 106 教程） | fix: 角色权限替换先删后插避免约束冲突 | 已提交 |
| 106e | （同 106 教程） | fix: 登录免外层事务与初始化脚本验证 | 已提交 |
| 106f | （同 106 教程） | fix: 失败通知重投时补发一次 | 已提交 |
| 106g | （同 106 教程） | fix: 停用端点的投递直接进入耗尽 | 已提交 |
| 106h | （同 106 教程） | fix: 管理台重复提交与额度输入防护 | 已提交 |
| 106i | （同 106 教程） | fix: 客户更新加行锁防状态覆盖 | 已提交 |
| 106j | （同 106 教程） | fix: 用量与权益分页排序加平局判定 | 已提交 |
| 106k | （同 106 教程） | feat: Nacos 生产认证与告警投递链路 | 已提交 |
| 105x | （同 105 教程） | docs: 补充网络边界加固教程 | 已提交 |
| 106x | （本教程自身提交） | docs: 补充全系统审计修复教程 | 已提交 |
| 104y | （同 104 教程） | docs: 补充上线前审计修复教程 | 已提交 |
| 103y | （同 103 教程） | docs: 添加上线体检 P1 项修复教程 | 已提交 |
| 102y | （同 102 教程） | docs: 添加上线阻断项修复教程 | 已提交 |
| 101y | （同 101 教程） | docs: 添加上线体检遗留项修复教程 | 已提交 |
| 107 | 107-go-live-hardening.md | fix: Outbox 投递增加多实例原子认领 | 已提交 |
| 107b | （同 107 教程） | fix: 生产 SMTP 强制启用 TLS | 已提交 |
| 107c | （同 107 教程） | docs: 补充反向代理与 TLS 部署说明 | 已提交 |
| 107x | （本教程自身提交） | docs: 补充上线前最后三项加固教程 | 已提交 |
| 108 | 108-open-api-signature.md | feat: 应用密钥增加 HMAC 签名密钥 | 已提交 |
| 108b | （同 108 教程） | feat: 网关校验开放 API 请求签名 | 已提交 |
| 108x | （本教程自身提交） | docs: 补充开放 API 签名教程 | 已提交 |
| 109 | 109-open-api-write-paths.md | feat: 开放 API 创建客户 | 已提交 |
| 109b | （同 109 教程） | feat: 开放 API 创建结账会话 | 已提交 |
| 109c | （同 109 教程） | feat: 开放 API 上报用量 | 已提交 |
| 109x | （本教程自身提交） | docs: 补充开放 API 写路径教程 | 已提交 |
| 110 | 110-developer-registration.md | feat: 开发者注册与邮箱验证 | 已提交 |
| 110x | （本教程自身提交） | docs: 补充开发者注册教程 | 已提交 |
| 111 | 111-launch-hardening.md | fix: 开放 API 限流按密钥哈希分桶 | 已提交 |
| 111b | （同 111 教程） | fix: 支付幂等键改为租户内唯一 | 已提交 |
| 111c | （同 111 教程） | test: 目录与 Webhook 迁移补真实数据库用例 | 已提交 |
| 111x | （本教程自身提交） | docs: 补充上线工程加固教程 | 已提交 |
| 112 | 112-catalog-tenant-isolation.md | feat: 目录按租户隔离 | 已提交 |
| 112x | （本教程自身提交） | docs: 补充目录租户隔离教程 | 已提交 |
| 113 | 113-entitlement-tenant-isolation.md | feat: 权益按租户隔离 | 已提交 |
| 113x | （本教程自身提交） | docs: 补充权益租户隔离教程 | 已提交 |
| 114 | 114-portal-and-dashboard.md | feat: 开发者门户注册与验证页 | 已提交 |
| 114b | （同 114 教程） | feat: 门户工作区展示密钥前缀并支持轮换 | 已提交 |
| 114c | （同 114 教程） | feat: 门户增加客户订阅与用量页 | 已提交 |
| 114d | （同 114 教程） | feat: 仪表盘增加业务指标 | 已提交 |
| 114x | （本教程自身提交） | docs: 补充门户与仪表盘教程 | 已提交 |
| 115 | 115-admin-users-and-ops-hardening.md | feat: 管理台增加用户与角色管理 | 已提交 |
| 115b | （同 115 教程） | docs: 补充许可证与贡献指南 | 已提交 |
| 115c | （同 115 教程） | fix: 开发环境 JWT 密钥改为外部注入 | 已提交 |
| 115d | （同 115 教程） | build: 镜像非 root 运行并补充 CI 扫描 | 已提交 |
| 115e | （同 115 教程） | build: 各服务构建上下文排除测试产物 | 已提交 |
| 115f | （同 115 教程） | feat: 定时任务增加数据库认领锁 | 已提交 |
| 115x | （本教程自身提交） | docs: 补充用户页与运维加固教程 | 已提交 |
| 116 | 116-console-ui-rework.md | feat: 管理台界面改为控制台分层风格 | 已提交 |
| 116x | （本教程自身提交） | docs: 补充界面重做教程 | 已提交 |
| 117 | 117-portal-checkout-style.md | feat: 门户与结账页统一控制台风格 | 已提交 |
| 117x | （本教程自身提交） | docs: 补充门户与结账风格教程 | 已提交 |
| 118 | 118-docs-quickstart.md | docs: 文档站补充快速开始与开放 API 说明 | 已提交 |
| 118x | （本教程自身提交） | docs: 补充文档站教程 | 已提交 |
| 119 | 119-dead-code-cleanup.md | chore: 清理未使用的配置与私有方法 | 已提交 |
| 119x | （本教程自身提交） | docs: 补充清理教程 | 已提交 |
| 120 | 120-open-api-paging.md | perf: 开放 API 列表改用数据库分页 | 已提交 |
| 120x | （本教程自身提交） | docs: 补充分页优化教程 | 已提交 |
| 121 | 121-tenant-scoped-authorization.md | feat: 增加租户级授权校验 | 已提交 |
| 121b | （同 121 教程） | build: 租户授权开关接入部署配置 | 已提交 |
| 121x | （本教程自身提交） | docs: 补充租户级授权教程 | 已提交 |
| 122 | 122-queue-depth-visibility.md | feat: 管理台增加队列深度查询 | 已提交 |
| 122x | （本教程自身提交） | docs: 补充队列深度教程 | 已提交 |
| 123 | 123-dashboard-trends.md | feat: 仪表盘增加近 14 天业务趋势 | 已提交 |
| 123x | （本教程自身提交） | docs: 补充仪表盘趋势教程 | 已提交 |
| 124 | 124-redis-shared-limits.md | feat: 网关限流与 nonce 去重接入 Redis | 已提交 |
| 124x | （本教程自身提交） | docs: 补充共享限流教程 | 已提交 |
| 125 | 125-admin-shell-rework.md | feat: 管理台外壳改为图标导航并修复移动端布局 | 已提交 |
| 125x | （本教程自身提交） | docs: 补充管理台外壳修改记录 | 已提交 |
| 126 | 126-checkout-tenant-id.md | fix: 托管结账按租户查询支付幂等键 | 已提交 |
| 126x | （本教程自身提交） | docs: 补充托管结账租户参数教程 | 已提交 |
| 127 | 127-renewal-payment-claim.md | fix: 续费先原子占用支付意图再顺延周期 | 已提交 |
| 127x | （本教程自身提交） | docs: 补充续费支付占用教程 | 已提交 |
| 128 | 128-checkout-paid-completion.md | fix: 内部完成结账必须验证成功支付意图 | 已提交 |
| 128x | （本教程自身提交） | docs: 补充完成结账支付校验教程 | 已提交 |
| 129 | 129-entitlement-partial-index.md | fix: 权益唯一索引只约束手工授予 | 已提交 |
| 129x | （本教程自身提交） | docs: 补充权益索引迁移教程 | 已提交 |
| 130 | 130-refund-subscription-only.md | fix: 退款只按订阅撤销权益与冲正账单 | 已提交 |
| 130x | （本教程自身提交） | docs: 补充退款归属严格化教程 | 已提交 |
| 131 | 131-refund-and-reference-indexes.md | fix: 退款单号与渠道引用增加唯一索引 | 已提交 |
| 131x | （本教程自身提交） | docs: 补充退款与渠道引用索引教程 | 已提交 |
| 132 | 132-payment-expiry-reconciliation.md | fix: 过期回收前先向渠道对账 | 已提交 |
| 132x | （本教程自身提交） | docs: 补充过期回收对账教程 | 已提交 |
| 133 | 133-refund-unknown-replay.md | fix: 结果未知的退款不再重放渠道请求 | 已提交 |
| 133x | （本教程自身提交） | docs: 补充退款未知状态教程 | 已提交 |
| 134 | 134-overdue-renewal-anchor.md | fix: 逾期续费同步计费锚点 | 已提交 |
| 134x | （本教程自身提交） | docs: 补充逾期续费锚点教程 | 已提交 |
| 135 | 135-wechat-notify-timestamp.md | fix: 微信通知校验时间戳窗口 | 已提交 |
| 135x | （本教程自身提交） | docs: 补充微信通知时间戳教程 | 已提交 |
| 136 | 136-outbox-capped-backoff.md | fix: Outbox 失败改为最长间隔重试 | 已提交 |
| 136x | （本教程自身提交） | docs: 补充 Outbox 退避教程 | 已提交 |
| 137 | 137-cors-and-verify-secret.md | fix: CORS 允许 PATCH 且 verify 不再返回签名密钥 | 已提交 |
| 137x | （本教程自身提交） | docs: 补充 CORS 与 verify 安全修复教程 | 已提交 |
| 138 | 138-preregistration-hijack.md | fix: 待验证账号重注册覆盖密码与显示名 | 已提交 |
| 138x | （本教程自身提交） | docs: 补充预注册劫持修复教程 | 已提交 |
| 139 | 139-system-endpoint-auth.md | fix: 系统端点改用 WebFilter 统一鉴权 | 已提交 |
| 139x | （本教程自身提交） | docs: 补充系统端点鉴权教程 | 已提交 |
| 140 | 140-tenant-path-scope.md | fix: 租户路径变量参与授权校验 | 已提交 |
| 140x | （本教程自身提交） | docs: 补充租户路径校验教程 | 已提交 |
| 141 | 141-resource-tenant-guard.md | fix: 账单与支付按资源归属校验租户 | 已提交 |
| 141x | （本教程自身提交） | docs: 补充资源归属校验教程 | 已提交 |
| 142 | 142-subscription-resource-guard.md | fix: 客户与订阅按资源归属校验租户 | 已提交 |
| 142x | （本教程自身提交） | docs: 补充客户订阅归属校验教程 | 已提交 |
| 143 | 143-grant-tenant-query.md | fix: 权益授予要求查询参数与请求体租户一致 | 已提交 |
| 143x | （本教程自身提交） | docs: 补充权益授予租户校验教程 | 已提交 |
| 144 | 144-webhook-reserved-ranges.md | fix: Webhook 拒绝保留网段与元数据地址 | 已提交 |
| 144x | （本教程自身提交） | docs: 补充 Webhook 地址校验教程 | 已提交 |
| 145 | 145-gateway-non-root.md | build: 网关容器改为非 root 运行 | 已提交 |
| 145x | （本教程自身提交） | docs: 补充网关容器权限教程 | 已提交 |
| 146 | 146-rbac-production-seed.md | fix: 生产库自举全部 RBAC 权限 | 已提交 |
| 146x | （本教程自身提交） | docs: 补充生产 RBAC 自举教程 | 已提交 |
| 147 | 147-notification-production-templates.md | fix: 生产库自举通知模板 | 已提交 |
| 147x | （本教程自身提交） | docs: 补充通知模板自举教程 | 已提交 |
| 148 | 148-smtp-forced-tls.md | fix: 生产 SMTP 强制 STARTTLS 并校验证书 | 已提交 |
| 148x | （本教程自身提交） | docs: 补充 SMTP 强制 TLS 教程 | 已提交 |
| 149 | 149-prometheus-prod-label.md | build: 生产 Prometheus 使用 prod 环境标签 | 已提交 |
| 149x | （本教程自身提交） | docs: 补充 Prometheus 环境标签教程 | 已提交 |
| 150 | 150-payment-idempotency-keys.md | fix: 支付与退款幂等键按次生成 | 已提交 |
| 150x | （本教程自身提交） | docs: 补充支付幂等键教程 | 已提交 |
| 151 | 151-401-refresh-before-logout.md | fix: 数据请求 401 先续期再登出 | 已提交 |
| 151x | （本教程自身提交） | docs: 补充 401 续期教程 | 已提交 |
| 152 | 152-payments-tenant-selector.md | fix: 支付页使用租户与客户选择器 | 已提交 |
| 152x | （本教程自身提交） | docs: 补充支付页租户选择教程 | 已提交 |
| 153 | 153-billing-tenant-selector.md | fix: 账单页使用租户与客户选择器 | 已提交 |
| 153x | （本教程自身提交） | docs: 补充账单页租户选择教程 | 已提交 |
| 154 | 154-notification-failed-retry.md | fix: 通知发送失败自动重试 | 已提交 |
| 154x | （本教程自身提交） | docs: 补充通知重试教程 | 已提交 |
| 155 | 155-outbox-metrics.md | feat: Outbox 投递计数指标 | 已提交 |
| 155x | （本教程自身提交） | docs: 补充 Outbox 指标教程 | 已提交 |
| 156 | 156-xff-and-sender.md | fix: XFF 取可信末跳且生产发件人必填 | 已提交 |
| 156x | （本教程自身提交） | docs: 补充 XFF 与发件人教程 | 已提交 |
| 157 | 157-nacos-dev-noise.md | build: 开发栈不再注入 Nacos 凭据 | 已提交 |
| 157x | （本教程自身提交） | docs: 补充 Nacos 日志噪声教程 | 已提交 |
| 158 | 158-openapi-sync.md | docs: 校对开放 API 契约 | 已提交 |
| 158x | （本教程自身提交） | docs: 补充契约对齐说明 | 已提交 |
| 159 | 159-webhook-retry-backoff.md | fix: Webhook 重试改为分钟到小时级退避 | 已提交 |
| 159x | （本教程自身提交） | docs: 补充 Webhook 退避教程 | 已提交 |
| 160 | 160-subscription-event-ordering.md | fix: 订阅事件按时间收敛并丢弃迟到事件 | 已提交 |
| 160x | （本教程自身提交） | docs: 补充订阅事件顺序教程 | 已提交 |
| 161 | 161-billing-event-ordering.md | fix: 账单消费按事件时间收敛 | 已提交 |
| 161x | （本教程自身提交） | docs: 补充账单事件顺序教程 | 已提交 |
| 162 | 162-status-all-instances.md | fix: 服务状态聚合覆盖全部实例 | 已提交 |
| 162x | （本教程自身提交） | docs: 补充状态聚合实例教程 | 已提交 |
| 163 | 163-migration-portability.md | fix: RBAC 迁移改为可移植写法并同步测试 | 已提交 |
| 163x | （本教程自身提交） | docs: 补充迁移可移植性教程 | 已提交 |
| 164 | 164-traceparent-propagation.md | fix: 服务间透传 traceparent | 已提交 |
| 165 | 165-throwable-redaction.md | fix: 异常堆栈同样脱敏 | 已提交 |
| 166 | 166-nonce-fallback.md | fix: Redis 故障时 nonce 退回内存去重 | 已提交 |
| 167 | 167-cny-aggregates.md | fix: 仪表盘金额聚合限定 CNY | 已提交 |
| 168 | 168-load-baseline.md | perf: 增加网关压测脚本与基线 | 已提交 |
| 169 | 169-trace-shared-client.md | fix: traceparent 透传抽成公共组件 | 已提交 |
| 170 | 170-redis-rate-limit-lua.md | fix: Redis 限流计数改为原子脚本 | 已提交 |
| 171 | 171-event-cursor-transaction.md | fix: 订阅事件游标与业务处理同事务 | 已提交 |
| 172 | 172-scheduling-pool.md | fix: 业务服务配置独立调度线程池 | 已提交 |
| 173 | 173-task-lock-flyway.md | fix: 任务锁表迁入 Flyway 并上报故障 | 已提交 |
| 174 | 174-task-lock-renewal.md | fix: 定时任务锁执行期间续租 | 已提交 |
| 175 | 175-checkout-reconcile-cursor.md | fix: 结账对账改为游标分页并关闭超窗弃单 | 已提交 |
| 176 | 176-disabled-customer-and-trial-resume.md | fix: 停用客户禁止续费并允许试用订阅恢复 | 已提交 |
| 177 | 177-refund-tenant-idempotency.md | fix: 退款幂等键改为租户内唯一 | 已提交 |
| 178 | 178-entitlement-consume-selection.md | fix: 权益扣减明确订阅选择规则 | 已提交 |
| 179 | 179-invoice-counter-race.md | fix: 账单编号计数器并发初始化冲突 | 已提交 |
| 180 | 180-gateway-throwable-redaction.md | fix: 网关日志异常堆栈同样脱敏 | 已提交 |
| 181 | 181-membership-client-trace.md | fix: 租户成员校验客户端透传 traceparent | 已提交 |
| 182 | 182-tenant-member-role-auth.md | fix: 租户成员管理校验调用者角色 | 已提交 |
| 183 | 183-redis-integration-tests.md | fix: Redis 限流脚本参数并补真实 Redis 测试 | 已提交 |
| 184 | 184-ci-supply-chain.md | ci: 依赖漏洞扫描改为阻断并审计前端依赖 | 已提交 |
| 185 | 185-migration-postgres-its.md | test: 账单支付订阅补 PostgreSQL 迁移集成测试 | 已提交 |
| 186 | 186-refund-concurrency-it.md | test: 退款预占补 PostgreSQL 并发集成测试 | 已提交 |
| 187 | 187-billing-finalize-concurrency-it.md | test: 账单定稿补 PostgreSQL 并发集成测试 | 已提交 |
| 188 | 188-outbox-claim-concurrency-it.md | test: Outbox 认领补 PostgreSQL 并发集成测试 | 已提交 |
| 189 | 189-outbox-backlog-metrics-alerts.md | feat: Outbox 增加积压与最老未发布年龄指标告警 | 已提交 |
| 190 | 190-webhook-exhausted-metrics-replay.md | feat: Webhook 耗尽投递增加指标告警与自动重放 | 已提交 |
| 191 | 191-notification-dlq-replay.md | feat: 通知死信队列自动重放并增加积压告警 | 已提交 |
| 192 | 192-frontend-multitab-refresh.md | fix: 前端多标签页续期协调并更新 401 重试令牌 | 已提交 |
| 193 | 193-frontend-lint-ci.md | ci: 前端接入 ESLint 并纳入持续集成 | 已提交 |
| 194 | 194-tenant-body-scope.md | fix: 租户拦截器解析 JSON 请求体 tenantId | 已提交 |
| 195 | 195-payment-tenant-resource-guard.md | fix: 支付意图与退款按资源归属校验租户 | 已提交 |
| 196 | 196-subscription-payment-reference.md | fix: 订阅侧全局占用支付引用防止重复使用 | 已提交 |
| 197 | 197-gateway-rate-limit-fallback.md | fix: Redis 限流故障时退回内存限流 | 已提交 |
| 198 | 198-multicurrency-stats-trends.md | feat: 统计与趋势按币种拆分 | 已提交 |
| 199 | 199-billing-subscription-tenant-guards.md | fix: 账单与订阅资源补租户归属校验 | 已提交 |
| 200 | 200-webhook-secret-encryption.md | feat: Webhook 端点密钥静态加密 | 已提交 |
| 201 | 201-open-api-signature-secret-channel.md | fix: 恢复开放 API 签名密钥校验链路 | 已提交 |
| 202 | 202-open-api-secret-encryption.md | feat: 开放 API 应用签名密钥静态加密 | 已提交 |
| 203 | 203-usage-entitlement-tenant-guards.md | fix: 用量与权益接口补租户归属校验 | 已提交 |
| 204 | 204-webhook-notification-tenant-guards.md | fix: Webhook 与通知接口补租户归属校验 | 已提交 |
| 205 | 205-catalog-tenant-guards.md | fix: 目录接口补显式租户归属校验 | 已提交 |
| 206 | 206-payment-stats-tenant-guards.md | fix: 支付统计与趋势补显式租户校验 | 已提交 |

# 第 36 步：并发控制与边界加固

本步处理四位审查者从不同角度发现的真实缺陷：并发下的重复扣款与丢失更新、
幂等键作用域、周期边界、Webhook 重复投递、通知并发发送，以及网关的安全默认值。

## 1. 本步目标

1. 支付确认与退款对支付意图加悲观写锁，并发确认只成功一次，退款累计不会突破原金额。
2. 账单明细、定稿、付款登记与作废对账单加写锁；已登记付款的账单单据不能直接作废。
3. 结账会话完成加写锁，并发完成只创建一条订阅。
4. 订阅周期到期由定时任务处理：计划取消转 `CANCELED`，其余转 `PAST_DUE`。
5. 用量幂等键按计量项唯一，重复键内容不一致返回 409；聚合区间统一为左闭右开。
6. 权益检查与扣减只选中当前时间落在周期内的有效权益，未来或过期周期不再遮蔽。
7. Webhook 投递按事件订阅过滤，投递前原子抢占，失败投递由定时任务自动重试，签名覆盖事件头。
8. 通知发送用条件更新抢占，避免并发重复发送。
9. 网关默认开启认证，非 dev 校验 JWT 密钥与 CORS；新增统一错误响应；状态接口按 `ADMIN` 角色放行。
10. 演示种子只在 dev profile 加载；密码按 UTF-8 字节数限制在 BCrypt 的 72 字节内。

## 2. 非目标

1. 不引入分布式锁或消息 Outbox；跨实例一致性仍以数据库行锁与唯一约束为主。
2. 不实现真实支付渠道、真实邮件渠道与 Webhook 目标地址的 DNS 固定。
3. 不实现分页。

## 3. 前置条件

1. 已完成第 35 步。
2. 已经执行过 V1/V2 迁移的数据库可以直接滚动升级；用量服务新增 V3 迁移。

## 4. 主要改动

### 支付

    PaymentIntentRepository.findByIdForUpdate
    PaymentService.confirmIntent        锁内校验与确认
    PaymentService.createRefund         锁内累计退款校验，幂等键同时校验金额

### 账单

    InvoiceRepository.findByIdForUpdate
    BillingService.addLine / deleteLine / finalizeInvoice / markPaid / voidInvoice
    voidInvoice                         已付款账单拒绝作废

### 订阅

    CheckoutSessionRepository.findByIdForUpdate
    SubscriptionRepository.findByIdForUpdate
    SubscriptionRenewalScheduler        周期到期扫描
    SubscriptionStatus.PAST_DUE         新增状态

### 用量

    V3__usage_idempotency_scope.sql     幂等键改为 (meter_id, idempotency_key)
    UsageEventRepository                区间改为 >= from 且 < to
    UsageRules.requireRange             起始时间必须早于结束时间

### 权益

    CustomerEntitlementRepository.findActiveForUpdate
    EntitlementService.check / consume  只评估当前周期

### Webhook

    WebhookDeliveryRepository.claimForAttempt
    WebhookRetryScheduler               自动重试到期投递
    WebhookRules.supportsEvent          按端点事件订阅过滤
    WebhookSignatures.sign              签名覆盖 timestamp、eventId、eventType、payload

### 通知

    NotificationMessageRepository.claimForSending / finishSending
    NotificationService.sendMessage     条件更新抢占，重复发送返回 409

### 网关与安全

    GatewayStartupGuard                 非 dev 校验 JWT 密钥、CORS 通配符；prod+dev 不再视为开发
    GatewayErrorWebExceptionHandler     路由错误与下游不可用统一响应
    SystemController                    非 dev 需要 ADMIN 角色
    SecurityStartupGuard                只校验实际使用的认证开关与 CORS
    application.yml                     认证默认开启，映射网关 JWT 密钥
    各服务 application-dev.yml          种子目录只在 dev 加载

## 5. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw verify

    cd frontend
    pnpm -r --if-present build
    pnpm -r --if-present test
    pnpm test:e2e

## 6. 预期输出

    Identity 18、租户 18、目录 32、订阅 31、支付 21、账单 29、
    用量 23、权益 28、Webhook 23、通知 25、网关 22，全部通过。

前端构建通过，api-client 10 个测试通过，Playwright 7 个用例通过、其余按项目跳过。

## 7. 设计取舍

1. 行锁只覆盖单个聚合根，跨服务一致性交给幂等键与状态机，不引入分布式事务。
2. 订阅到期不自动续费：没有真实扣款渠道时自动续期等于免费延长服务，
   因此进入 `PAST_DUE` 等待新的结账会话。
3. Webhook 抢占后状态为 `SENDING`，进程崩溃会留下该状态；定时任务只扫描
   `RETRYING`，运维可通过手动重试接口恢复。更强的处理需要租约与超时回收。
4. 用量区间改为左闭右开，与账单周期语义一致，相邻周期共享端点不会重复计量。
5. 网关错误响应不返回上游堆栈与目标地址。

## 8. 已知限制

1. 账单编号计数器已预置 2020-01 到 2040-12；范围外首次出账仍可能发生唯一键冲突，
   需要新增迁移扩容或数据库级 upsert。
2. 内部接口没有统一租户过滤，依赖容器网络隔离；跨租户隔离需要在内部契约中传入租户 ID。
3. Webhook 仍允许 http，且私网校验与连接解析之间存在 DNS 重绑定窗口；
   生产接入时应只允许 https 并固定解析结果。
   （后续：第 105 步改用建连时 DNS 解析器，重绑定窗口已消除。）
4. 并发行为通过代码审查与顺序回归验证，尚未加入多线程集成测试。
5. 通知仍是日志渠道，真实邮件或短信提供方需要另行接入。

## 对应提交

    fix: 加固并发控制与边界处理
    5c0dd94

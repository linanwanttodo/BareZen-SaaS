# 第 107 步：上线前最后三项加固

第 106 步审计收尾留下三项与上线直接相关的遗留项：Outbox 多实例重复发布、
生产 SMTP 可能明文投递、部署文档缺少可照抄的反向代理与 TLS 配置。
本步逐项关闭，让「单实例上线」之外也不再依赖口头约定。

## 1. Outbox 多实例原子认领

支付与订阅服务的 Outbox 调度器原来按「查询 50 条到期事件、逐条投递、
保存」执行。两个实例同时扫描会拿到同一批记录，各自向 RabbitMQ 发布一次。
消费端大多按业务键幂等，但重复事件仍会放大回调和通知副作用。

修复：

1. 两张 Outbox 表新增 `claimed_at`（支付 V8、订阅 V11）。
2. 扫描查询排除「已被认领且认领未超时」的记录；认领超过 2 分钟视为实例
   崩溃，其他实例可以重新接管。
3. 每条事件先执行条件更新认领：

       update payment_outbox_events
       set claimed_at = :now
       where id = :id
         and published_at is null
         and next_attempt_at <= :now
         and (claimed_at is null or claimed_at < :staleBefore)

   并发实例中只有一个更新返回 1，其余实例跳过本轮。
4. 投递成功后标记 `published_at` 并清空认领；失败时记录尝试次数与退避时间、
   清空认领。认领更新各自独立事务，不在持有数据库锁时等待 broker 确认。
5. 语义仍是至少一次：进程在 broker 确认后、标记发布前崩溃时事件会重投，
   消费端必须继续按事件标识幂等。

这样横向扩容支付或订阅服务不会重复发布 Outbox 事件。退款对账、订阅续期、
结账补偿与通知回收等其余定时任务仍按单实例设计，见部署文档已知限制。

新增单元测试覆盖三条路径：认领失败跳过投递、broker 确认后标记发布、
投递失败释放认领并按退避重排。

## 2. 生产 SMTP 强制 TLS

`application.yml` 中 `mail.smtp.starttls.enable` 默认 false，本地 MailHog
需要明文；生产覆盖 compose 默认把 `BAREZEN_SMTP_STARTTLS` 设为 true，但
操作者误设为 false 时服务会静默使用明文 SMTP，凭据与邮件内容可被窃听。

`SmtpNotificationProvider` 构造时增加校验：prod profile 下 STARTTLS 与
SSL 都为 false 时直接抛异常，服务启动失败，而不是退化为明文投递。
开发环境不受影响，仍可连接本地明文邮件服务器。隐式 TLS 通过
`spring.mail.properties.mail.smtp.ssl.enable=true` 开启。

## 3. 反向代理与 TLS 部署说明

`docs/DEPLOYMENT.md` 增加可直接照抄的 nginx 配置：443 终止 TLS、80 跳转
HTTPS、转发 `X-Forwarded-For` 与 `X-Forwarded-Proto`；并说明：

1. 只代理网关 8080，管理端口 19090 以及 PostgreSQL、RabbitMQ、Nacos、
   Prometheus、Grafana 不对外。
2. 把反向代理地址写入 `BAREZEN_GATEWAY_TRUSTED_PROXIES`。网关只接受
   受信代理转发的 `X-Forwarded-For`，其他来源的同名头被忽略，防止客户端
   伪造来源地址绕过限流。
3. 支付渠道回调地址、`BAREZEN_PLATFORM_API_BASE`、`BAREZEN_PLATFORM_DOCS_URL`
   与 CORS 白名单统一使用公网 HTTPS 域名。

已知限制同步更新：Outbox 发布已支持多实例原子认领，其余定时任务仍是
单实例设计，水平扩容前需要分布式锁或任务认领。

## 4. 验证

后端三个受影响模块：

    cd backend
    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ../mvnw -pl services/barezen-payment-service,services/barezen-subscription-service,services/barezen-notification-service test

    Payment 93 个测试、Subscription 70 个测试、Notification 42 个测试，
    全部通过。

全量验证：

    ../mvnw verify

    672 个测试（669 单元 + 3 集成），0 失败、0 错误、0 跳过。

迁移与认领 SQL 另在真实 PostgreSQL 16 容器中验证：V8/V11 正常加列；
首次认领更新 1 行，重复认领更新 0 行；到期扫描排除已认领记录；
认领超时后可以重新接管；发布标记重复执行幂等。

## 对应提交

| 提交 | 说明 |
|---|---|
| 042fcea | fix: Outbox 投递增加多实例原子认领 |
| fa8826e | fix: 生产 SMTP 强制启用 TLS |
| 978d9b6 | docs: 补充反向代理与 TLS 部署说明 |

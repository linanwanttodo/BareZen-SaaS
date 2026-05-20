# 第 85 步：网关鉴权与权益按订阅隔离

上一步引入的内部服务令牌在网关上存在两个缺口：网关会透传客户端携带的内部令牌头，
造成权限点旁路；网关自身调用租户校验 API Key 时没有携带令牌，生产开放 API 会 401。
同时权益撤销仍按客户维度，一个订阅的暂停或取消会波及同客户其他订阅与手工授权。
本步修复这三类问题，并让暂停恢复保留已用配额。

## 1. 网关剥离内部令牌头

`GatewayAuthFilter.filter` 在处理任何请求前先调用 `stripInternalToken`：

1. 请求带 `X-BareZen-Internal-Token` 时无条件移除，覆盖公开、管理端、开放 API
   与认证关闭的全部分支。
2. 服务间互调直连服务地址（`http://catalog-service:8080`），不经过网关，
   剥离不影响内部调用。
3. `GatewayAuthFilterTest` 新增 `stripsClientSuppliedInternalToken`：
   客户端携带该头时，下游收到的请求必须不含该头。

这样登录用户即使拿到共享令牌，也无法借网关绕过 `@RequiresPermission`。

## 2. 网关 API Key 校验携带内部令牌

`TenantApiKeyVerifier` 向租户服务 `/internal-api/v1/tenants/applications/verify`
发起调用，此前只带 `X-Api-Key`。生产开启认证后，该内部接口带
`@RequiresPermission("TENANT.READ")`，租户服务返回 403，网关把错误吞掉后
按 401 处理，所有 `/open-api/**` 调用失败。

修复：

1. 网关读取 `barezen.security.internal-token`，非空时在 verify 请求上添加
   `X-BareZen-Internal-Token`。
2. 网关 `application.yml` 与 `application-prod.yml` 补充配置项。
3. `docker-compose.yml` 网关服务补充 `BAREZEN_INTERNAL_TOKEN` 环境变量，
   `.env.example` 增加样例说明。

## 3. 启动守卫要求内部令牌

非 dev 环境在认证开启时，若 `barezen.security.internal-token` 为空，服务仍能
启动，但内部调用会 403、账单静默丢失。

修复：`BareZenSecurityProperties` 增加 `internalToken`，
`SecurityStartupGuard` 在非 dev 分支校验非空，启动直接失败并给出明确日志。
`SecurityStartupGuardTest` 补充 `prodWithoutInternalTokenFails`。

## 4. 权益按订阅隔离

`customer_entitlements` 增加可空 `subscription_id`：

迁移 `V4__customer_entitlement_subscription.sql`：

    ALTER TABLE customer_entitlements ADD COLUMN subscription_id uuid;

    CREATE INDEX idx_customer_entitlements_subscription
        ON customer_entitlements (subscription_id, status);

    CREATE UNIQUE INDEX uk_customer_entitlements_sub_period
        ON customer_entitlements (subscription_id, feature_code, period_start)
        WHERE subscription_id IS NOT NULL;

    CREATE UNIQUE INDEX uk_customer_entitlements_manual_period
        ON customer_entitlements (customer_id, feature_code, period_start)
        WHERE subscription_id IS NULL;

1. 订阅授予写入 `subscription_id`；手工授权保持 null，两个部分唯一索引分别保证唯一。
2. 实体增加字段并移除全表唯一约束（唯一性交给部分索引）。
3. 撤销改为按订阅：`RefundRevocationService` 新增
   `revokeActiveEntitlementsBySubscription`，监听器在 canceled/expired/paused
   事件传入 `subscriptionId`，只撤销该订阅的行。退款路径仍按客户撤销。
4. `grantForSubscription` 判重改为按 `(subscriptionId, featureCode, periodStart)`；
   对已 REVOKED 的同周期行重新激活而不是跳过。
5. 仓储新增 `findBySubscriptionIdAndStatus`、
   `findBySubscriptionIdAndFeatureCodeAndPeriodStart`、
   `findFirstBySubscriptionIdAndFeatureCodeOrderByPeriodStartDesc`。

## 5. 暂停恢复保留已用配额

恢复暂停时不能新建 `usedValue=0` 的新行，否则同一付费周期可重复获得额度。

新增 `SubscriptionEntitlementService.resumeForSubscription`：

1. 按订阅与功能取最新权益行，存在则复用该行。
2. 顺延 `periodStart/periodEnd`、重新激活，`usedValue` 保持不变。
3. 监听器对 `resumed` 事件按 `detail` 是否含 `fromPause` 区分：
   暂停恢复走 `resumeForSubscription`，撤销周期末取消仍走
   `grantForSubscription`（同周期已存在，幂等跳过）。

## 6. 创建事件允许归档价格补开发票

价格在支付成功到结账完成之间被归档时，创建事件仍会因 `active=false` 被跳过，
客户已付款却无账单。监听器把 `EVENT_CREATED` 也纳入归档放行；
试用判定在服务首行先行返回，不会误出账。

## 7. 结账轮询瞬时失败不卡死

`pay()` 的异常分支原先一律 `stopPolling()`，瞬时 503 或网络错误会让页面
停在“等待支付确认”且按钮禁用、无法重试。修复：仅 `COMMON_CONFLICT` 分支
停止轮询，瞬时错误保留轮询交由下一轮重试。

## 8. Webhook 重放条件更新

`retryDelivery` 对 `EXHAUSTED` 记录原先在内存中重置后 `save` 整行，
并发重试时后写者会把已投递结果覆盖回 PENDING，并触发重复投递。

修复：仓储新增条件更新 `resetExhausted`，只允许从 `EXHAUSTED` 复位为
`PENDING`、清零次数与错误；服务不再保存旧快照，随后由既有的
`claimForAttempt` 原子抢占，保证同一时刻只有一个请求发起投递。

## 9. 时间精度归一

判重与存储的时间统一在服务层截断到微秒
（`EntitlementRules.normalizeInstant`），与数据库 `timestamptz` 精度一致，
避免纳秒输入导致判重失配。

## 10. 测试

1. `GatewayAuthFilterTest.stripsClientSuppliedInternalToken`。
2. `SecurityStartupGuardTest.prodWithoutInternalTokenFails`。
3. `SubscriptionEntitlementServiceTest`：授予写入订阅归属、REVOKED 重新激活、
   `resumeForSubscription` 保留已用配额并顺延周期。
4. `SubscriptionEntitlementListenerTest`：按订阅撤销、暂停恢复、无关事件忽略。
5. 托管结账 e2e 定位器改为精确匹配标题，避免同时命中提示文本。

## 11. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"

    ./mvnw -pl backend/gateway/barezen-gateway -am test
    ./mvnw -pl backend/services/barezen-entitlement-service -am test
    ./mvnw verify

    cd frontend
    pnpm --filter hosted-checkout build
    pnpm test:e2e

## 12. 预期输出

全量 454 个测试通过；e2e 冒烟 8 个用例通过、16 个跨项目跳过。

## 13. 手工验证

1. 携带内部令牌头经网关访问带权限点的管理接口：返回 403，下游请求不含该头。
2. 生产配置内部令牌后调用 `/open-api/v1/**`：正常返回，不再 401。
3. 非 dev 且认证开启但缺少内部令牌：启动失败并提示配置项。
4. 客户有两个订阅，暂停 A 后 B 的权益保持有效；恢复 A 后 A 的已用配额不归零。
5. 价格归档期间支付成功后完成结账：创建事件仍生成账单。

## 14. 设计取舍

1. 网关入口统一剥离内部令牌，而不是逐分支清理。公开、开放、受保护路径
   都可能被利用，入口处一次处理更可靠。
2. 静态共享令牌仍是纵深防线的弱项，后续可替换为短期服务令牌或 mTLS。
3. 部分唯一索引替代全表唯一约束：订阅授权按订阅隔离，手工授权保持原语义。
4. 暂停恢复复用权益行而不是新建，避免同一付费周期额度重复。
5. 判重前把时间截断到微秒，使应用层判重与数据库存储口径一致。

## 15. 对应提交

    adbf4ba fix: 网关剥离内部令牌并携带内部令牌校验 API Key
    d426e17 fix: 生产启动守卫要求内部令牌
    d4cdf6f fix: 权益按订阅隔离与暂停恢复保留配额
    0654ed2 fix: 创建事件归档价格补开发票与结账轮询恢复
    57af1fa fix: Webhook 重放改为条件原子更新

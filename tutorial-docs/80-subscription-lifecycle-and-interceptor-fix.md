# 第 80 步：订阅试用暂停过期与权限拦截器注册

第 27 步创建订阅后状态只有 ACTIVE 与 CANCELED，本步补齐订阅完整生命周期：
试用、暂停、宽限过期三种状态与对应状态机，同时修复两个上一步遗留问题：
权限拦截器此前注解写好了却没有真正注册，价格迁移版本号与开发种子冲突。

## 1. 订阅状态与数据模型

`SubscriptionStatus` 扩展为 7 个状态：

    INCOMPLETE, TRIALING, ACTIVE, PAST_DUE, PAUSED, EXPIRED, CANCELED

1. `TRIALING`：试用周期。完成结账会话时请求体携带 `trial: true`，
   订阅以 TRIALING 创建；周期结束未续费进入 `PAST_DUE`。
2. `PAUSED`：暂停。只有 ACTIVE 可以暂停，试用中不允许暂停，
   避免试用被无限顺延。暂停期间计费周期冻结。
3. `EXPIRED`：过期。`PAST_DUE` 超过宽限期后进入 EXPIRED。

新增迁移 `V4__subscription_paused_at.sql`：

    ALTER TABLE subscriptions ADD COLUMN paused_at timestamptz;
    CREATE INDEX idx_subscriptions_status_updated
        ON subscriptions (status, updated_at);

1. `paused_at` 记录暂停时间，恢复时按暂停时长顺延周期。
2. `(status, updated_at)` 索引供宽限扫描使用（按更新时间找旧 PAST_DUE）。

种子版本号注意：Flyway 把 `db/migration` 与 `db/seed` 两个 location
合并进同一个版本号空间。catalog 的 `V2__price_versions.sql`（进度 79）
与 `V2__catalog_seed.sql` 撞号，重命名为 `V3__price_versions.sql`。

## 2. 状态机规则

`SubscriptionRules` 新增四个转移判定：

1. `canPause`：只有 ACTIVE 可以暂停。
2. `canResumeFromPause`：只有 PAUSED 可以恢复。
3. `canScheduleCancel` / `canCancelNow`：ACTIVE 或 TRIALING 都可计划/立即取消。
4. `everyStatusHasExplicitTransitionExpectation` 测试对枚举全量 switch：
   新增状态必须在该表中补规则，防止漏配转移。

`SubscriptionService` 新增四个方法：

1. `pauseSubscription`：ACTIVE -> PAUSED，写入 `pausedAt`，
   发布 `subscription.subscription.paused` 事件。
2. `resumePausedSubscription`：PAUSED -> ACTIVE，周期起点与终点
   各顺延暂停时长，清空 `pausedAt`，发布 `resumed(fromPause)` 事件。
3. `processDueSubscription`：ACTIVE 且已计划取消 -> CANCELED；
   ACTIVE 其余 -> PAST_DUE；TRIALING -> PAST_DUE（试用无扣款，到期直接待处理）。
4. `expireSubscription`：PAST_DUE 且超过宽限期 -> EXPIRED。

试用创建：`CompleteCheckoutSessionRequest` 增加 `Boolean trial` 字段。
注意是包装类型而不是 `boolean`——Jackson 3 对 record 的 primitive `boolean`
在字段缺失时会抛 `Cannot map null into type boolean`，改包装类型并在
record 上提供 `isTrial()` 辅助方法，缺省视为 false。不要添加多个构造器，
否则 Jackson 反序列化会产生歧义。

## 3. 定时任务

`SubscriptionRenewalScheduler` 一轮扫描做两件事：

1. 到期扫描：查 `currentPeriodEnd <= now` 的 ACTIVE/TRIALING 订阅，
   逐个 `processDueSubscription`。
2. 宽限扫描：查 `status='PAST_DUE'` 且 `updatedAt` 超过宽限期的订阅，
   逐个 `expireSubscription`。

宽限期默认 14 天，配置项 `barezen.subscription.expire-grace-days`；
扫描间隔 `barezen.subscription.due-check-interval-ms`（默认 60 秒）。

## 4. 接口

    POST /internal-api/v1/subscriptions/subscriptions/{id}/pause
    POST /internal-api/v1/subscriptions/subscriptions/{id}/resume-pause
    POST /internal-api/v1/subscriptions/subscriptions/{id}/process-due
    POST /internal-api/v1/subscriptions/subscriptions/{id}/expire

四个接口都需要 `SUBSCRIPTION.WRITE` 权限；`process-due` 与 `expire`
供调度器内部轮询调用。结账完成接口增加 `trial` 请求参数。

## 5. 权限拦截器注册修复

第 78 步为各服务内部控制方法添加了 `@RequiresPermission` 注解，
但拦截器实际没有生效：`BareZenWebAutoConfiguration` 里定义的
`WebMvcConfigurer` Bean 与 Spring MVC 的自动配置互相判定
（`@ConditionalOnMissingBean` 不匹配），`addInterceptors` 从未被调用。
结果是「注解在，校验不在」，各服务内部接口实际未按权限强制。

修复方式：

1. 移除自动配置中的 `WebMvcConfigurer` Bean，只保留
   `GlobalExceptionHandler` 与 `PermissionInterceptor` 两个 Bean。
2. 新增独立配置类 `PermissionInterceptorConfiguration`，
   `@Configuration(proxyBeanMethods = false)` 实现 `WebMvcConfigurer`，
   在 `addInterceptors` 中注册 `PermissionInterceptor`。
3. 自动配置类用 `@Import(PermissionInterceptorConfiguration.class)` 引入。

   关键点是「`WebMvcConfigurer` 交给独立配置类并显式 @Import」，
   而不是做成自动配置内的条件化 Bean：条件化注册在 Spring Boot 4 下不可靠，
   显式导入行为可预期。

`PermissionInterceptor` 本身逻辑不变：读取网关写入的
`X-BareZen-Permissions` 头，逐个比对 `@RequiresPermission` 的权限点，
缺少即抛 403；认证开关关闭（dev）时不校验。

## 6. 测试

订阅服务 `SubscriptionApiTest` 新增（+129 行）：

1. `pausesAndResumesSubscriptionWithPeriodShift`：暂停 -> PAUSED 且写入
   pausedAt；重复暂停幂等；恢复 -> ACTIVE，currentPeriodEnd 顺延。
2. `pausingTrialingSubscriptionReturnsConflict`：trial 完成结账 -> TRIALING；
   暂停返回 409；立即取消成功。
3. `expiringPastDueSubscriptionAfterGrace`：改短周期后 process-due ->
   PAST_DUE；expire -> EXPIRED；重复 expire 幂等。
4. `pauseAndResumeRejectWrongStates`：非 PAUSED 订阅 resume-pause 409。

`SubscriptionRulesTest` 新增（+50 行）：

1. `pauseAndResumeRulesMatchStateMachine`：各状态暂停/恢复判定。
2. `everyStatusHasExplicitTransitionExpectation`：枚举全量 switch。

`GatewayAuthFilterTest` 增加权限点头的网关透传用例；
`CatalogApiTest` 增加 `archiveUnknownPriceReturnsNotFound`：
归档不存在的价格 404、套餐不存在 404、无生效价格时 `active-price` 404。

租户服务新增 `TenantPermissionTest`（5 个用例，真实 HTTP）：

租户服务新增 `TenantPermissionTest`（5 个用例，真实 HTTP）：

1. `writeWithoutPermissionIsForbidden` / `writeWithPermissionIsAllowed`
2. `readWithoutPermissionIsForbidden` / `readWithPermissionIsAllowed`
3. `missingPermissionHeaderIsForbidden`

该测试 `barezen.security.authentication-enabled=true` 启动，
随机端口发真实 HTTP 请求，缺权限 403、有权限 200，证明拦截器真正生效。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"

    ./mvnw -pl backend/services/barezen-subscription-service -am test
    ./mvnw -pl backend/services/barezen-catalog-service -am test
    ./mvnw -pl backend/services/barezen-tenant-service -am test
    ./mvnw verify

## 8. 预期输出

订阅模块 43 个测试（API 23、规则 8、结账 9、结账渠道 2、应用启动 1）通过；
catalog 模块增加归档 404 与无生效价格 404 用例；全量 435 个测试通过。

## 9. 手工验证

1. dev 启动订阅服务，确认 Flyway 执行 V4（paused_at 列与状态索引）。
2. 完整创建客户 -> 结账会话 -> 完成：ACTIVE，currentPeriodEnd 正常。
3. POST pause：status=PAUSED、pausedAt 非空；再次 pause 200；
   周期内 renew/cancel 返回 409。
4. POST resume-pause：status=ACTIVE、pausedAt 为空、周期终点顺延。
5. trial=true 完成结账：status=TRIALING；pause 返回 409；立即 cancel 200。
6. 把周期截止改到过去，process-due -> PAST_DUE；等宽限期（可调小配置）后
   expire -> EXPIRED。
7. 认证开启后带/不带权限头访问内部接口：分别 200/403。

## 10. 设计取舍

1. `paused_at` 而不是独立暂停表。恢复只需读取单个时间点，
   多轮暂停累计顺延依赖旧值，不需要流水。
2. 试用不允许暂停。否则反复「试用-暂停」可无限延长免费周期，
   等宽限期到期机制也会被绕过。
3. 暂停恢复后周期整体顺延而不是立即起新周期。用户暂停期间未获得服务，
   顺延保证「已付周期完整」，符合订阅权益直觉。
4. 到期扫描与宽限扫描放在同一调度器轮询，但两个批次独立捕获异常：
   单条失败不阻断整轮。
5. 拦截器注册用独立配置类 + @Import，而不是条件 Bean。
   Spring 对条件化的 WebMvcConfigurer 判定不可靠，显式配置更可预期。

## 11. 对应提交

    8c96503 feat: 订阅试用暂停过期状态与测试
    1922842 fix: 注册权限拦截器并补充集成测试
    92c788c fix: 重命名价格版本迁移避免种子版本冲突

前两个提交已入账；第三个为本步的价格迁移重命名提交。
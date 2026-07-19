# 第 101 步：上线体检遗留中危项修复

上线体检报告遗留了一批中危项修复成果与三个未决口子。本步逐一复核后落地：
内部接口默认拒绝、平台管理员自举、登录审计真实来源、Webhook 目标地址校验、
Stripe 签名常量时间比较、开放用量聚合契约、过期权益落定、消费端幂等冲突区分、
死信现场依赖既有事件头，以及事件契约对齐真实生产者。
每项独立提交，教程按台账子编号对应。

## 1. 内部接口默认拒绝（SX-3）

`PermissionInterceptor` 原先只校验声明了 `@RequiresPermission` 的方法：
没有权限点的方法在认证开启的生产环境默认放行，`/internal-api/**` 下
任何无权限点的端点都成了容器网络内的匿名入口。

改为：`/internal-api/**` 下未声明权限点的 handler 必须显式标注新的
`@PermittedInternal`（方法级或类级），否则统一拒绝并返回
`COMMON_FORBIDDEN`。网关剥离伪造头后，容器网络内的调用只有两种合法形态：

1. 声明了权限点的端点：按 `X-BareZen-Permissions` 校验。
2. 显式 `@PermittedInternal` 的端点：无权限点但受容器网络隔离保护，
   例如按调用者身份查询的 `/internal-api/v1/tenants/my`、各服务的
   service-info、支付渠道回调。

随之删除了无鉴权的 `POST /internal-api/v1/identity/authenticate`
（公开登录的冗余副本），教程 24 与 82 已加标注。

## 2. 平台管理员自举（FA-2）

`PLATFORM_ADMIN` 角色与 `PLATFORM.SYSTEM.READ` 权限原先只在 `db/seed`
里创建，生产不加载种子，网关 `/platform-api/v1/system/services` 在生产永远 403。

新增迁移 `V6__platform_admin_bootstrap.sql`：固定 UUID + `WHERE NOT EXISTS`
保证幂等；`db/migration` 与 `db/seed` 共用版本号空间，V6 未被占用。
配套迁移测试 `PlatformAdminBootstrapMigrationTest` 只加载 `db/migration`
（基线 5 之后），在 H2 PostgreSQL 模式下验证角色、权限与关联就位。
`docs/DATABASE.md` 补充了「固定角色必须放 `db/migration`」的分工说明。

管理端同步区分 403 与其他错误：`shared-utils` 的 `PlatformApiError`
携带 HTTP 状态码并新增 `isForbiddenError`；仪表盘把环境信息与服务状态
拆开加载，403 时环境卡片仍然可用；服务状态页显示权限不足专属文案。

## 3. 登录审计记录真实来源（SX-2）

`UserService.login` 原先把空 IP / User-Agent 写进 `login_records`。
现在由 `AuthController` 从当前请求取 `request.getRemoteAddr()` 与
`User-Agent` 头，显式传给服务层；未注册邮箱、密码错误、锁定、禁用、
成功五种记录都带真实来源。超长字段按 `login_records` 列宽截断
（IP 64、User-Agent 300）。同时删除了零调用的 2 参 `login` 重载。

## 4. Webhook 目标地址校验（WN-4）

投递前校验从「构造 URL 时」挪到「请求构造完成之后、建连之前」，
抽出 `TargetAddressPolicy`：解析结果任一命中即拒绝（主机名可能同时
返回公网与内网地址），覆盖 IPv6 唯一本地地址 fc00::/7，IPv6 zone 后缀剥离。

DNS 重绑定窗口无法在 JDK 21 `HttpClient` 下消除（无 resolver 钩子，
固定 IP 建连会破坏 HTTPS 的 SNI 与证书校验）。按保守原则明确接受该风险，
`docs/SECURITY.md` 第 6 节加运维约束（出站 443/80、生产禁止内网解析）、
第 8 节写明残余窗口与签名兜底的推理。

> 后续：第 105 步改用 Apache HttpClient 的自定义 DNS 解析器，在建连时完成
> 校验与解析，窗口已消除；本条保留为当时的状态记录。

## 5. Stripe 签名常量时间比较（SX-8）

`StripeProvider.parseWebhook` 的签名比较从 `equalsIgnoreCase` 改为
`MessageDigest.isEqual`，补 4 个用例：篡改签名拒绝、大写签名拒绝
（HMAC 十六进制输出为小写）、空签名拒绝、以及原有用例。

## 6. 开放用量聚合（SX-6 / UE-7）

### 零用量契约恢复

开放聚合曾把「该客户在本租户下没有任何用量记录」当 404，与教程 62
明示的 `{"total":0,"eventCount":0}` 契约冲突。恢复为零用量返回 0：

1. 聚合查询本身按租户的计量项过滤，外来客户只能得到 0，不存在跨租户泄露。
2. 客户归属校验没有安全收益，却破坏了幂等查询语义。
3. 计量项不存在或不属于当前租户仍返回 404，与「客户无用量」区分开。

为此删除了 `requireCustomerUsageInTenant` 与 `countEventsForTenantCustomer`，
以及只为该查询服务的 `V5` 索引迁移（未提交过，本地开发库如已应用过
该迁移，需手工删行再删索引）。`docs/API.md` 与教程 62 同步。

### 上报幂等回放

`recordEvent` 并发同键上报时，唯一约束冲突原先直接返回 409。现在写入
以独立短事务提交（`UsageEventWriter`），冲突后回查已有事件：内容一致
按幂等重放返回，不一致或已作废才返回 409，与串行路径行为一致。

## 7. 过期权益不再计入有效集合（UE-8）

开放权益查询原先按存储状态 `ACTIVE` 过滤，周期已结束的行会混入。
`EntitlementRules.effectiveStatus` 把「存储 ACTIVE 但周期已结束」按
`EXPIRED` 处理：有效集合查询改用「周期结束晚于当前时刻」的排序查询，
固定按周期起点倒序，开放接口内存分页不再重复或漏行。退款撤销时，
周期已过的行落定为 `EXPIRED` 而不是 `REVOKED`，撤销审计反映真实状态。

## 8. 消费端幂等冲突区分（DC-7）与死信现场（PC-7）

`DataIntegrityViolationException` 原先一律按「重复事件」确认，编号冲突、
计数器并发插入等真实失败被静默吞掉。账单与权益两处监听器现在先按业务键
回查（订阅 + 周期起点）：能回查到同周期行才按幂等确认，否则重新抛出，
让重试与死信机制接手；回查自身失败时保守按真实失败处理。

死信现场不再另造失败码头：`EventMessages.applyFailureHeaders` 无生产
调用方，已删除。`docs/EVENTS.md` 说明 DLQ 定位与重放依赖 broker 追加的
`x-death` 与发布写入的 `x-event-id` / `x-event-type` / `x-trace-id`；
`scripts/replay-dlq.py` 重放时保留原消息头（剔除 `x-death`），
不再丢事件元数据。消费重试补「重试成功」「重试耗尽进死信」「退避被
中断 nack 重入队」用例，退避策略可注入。

## 9. 事件契约对齐真实生产者（PC-2）

`EventTypes` 从 14 个类型收敛到 11 个：删除没有真实生产者的
`payment.order.*`、`subscription.activated`、`billing.invoice.*`、
`usage.event.recorded`、`entitlement.*`，新增真实发布的
`subscription.cancel_scheduled` 与 `subscription.past_due`。
生产者与消费者统一引用常量；事件类型正则允许段内下划线；
新增 `EventTypesAlignmentTest` 对齐测试，防止契约再次漂移。

## 10. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw verify

各模块本轮实测：

| 模块 | 结果 |
|---|---|
| common-web + 10 个服务（SX-3 涉及面） | 529 个测试，0 失败 |
| usage-service（SX-6/UE-7 后复跑） | 39 个测试，0 失败 |
| entitlement-service（UE-8 后复跑） | 47 个测试，0 失败 |
| common-messaging（PC-7 后复跑） | 27 个测试，0 失败 |

全量验证（全部提交后实测）：

    ./mvnw verify   # BUILD SUCCESS，580 个测试，0 失败，2 分 25 秒

交接时口径 591 按测试注解统计；本步净减 8 个用例，全部随死代码删除
（失败码头构造 3 个）与零用量行为回退（归属校验单测 5 个）一并移除，
替代覆盖在 `UsageApiTest` 的开放聚合用例中，详见第 6、8 节。

前端：

    cd frontend
    pnpm -r test        # shared-utils 5、api-client 14、admin-console 3 通过
    pnpm -r typecheck   # 8 个包全部通过
    pnpm -r build       # 四个应用与文档站构建通过
    pnpm test:e2e       # 8 通过，16 为「仅限对应项目」的结构性跳过

生产编排校验：

    cd infrastructure
    BAREZEN_INTERNAL_TOKEN=test \
    BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS=https://app.example.com \
    BAREZEN_SMTP_HOST=smtp.example.com \
    docker compose --profile infra --profile backend \
      -f docker-compose.yml -f docker-compose.prod.yml config >/dev/null
    # 通过

## 11. 设计取舍

1. 内部接口「默认拒绝 + 显式白名单」比「默认放行 + 注解补充」安全：
   新增端点忘记声明权限时，错误方向是拒绝而不是放行。
2. 零用量返回 0 而不是 404：聚合已按租户计量项过滤，无泄露；
   归属校验把「新客户还没有用量」变成可感知的契约回归。
3. DNS 重绑定按「明确接受 + 运维约束」处理而不是假装已修复。
   JDK HttpClient 无 resolver 钩子，按 IP 建连需自定义 socket 工厂并
   牺牲标准 HTTPS 校验，可用性代价大于窗口风险。
4. 死信现场删自定义失败头而不是接线：接线需要在消息核心做
   republish + ack 的行为变更且缺乏集成测试兜底；`x-death` + 事件头
   已覆盖定位与重放。
5. 事件契约以真实生产者为唯一事实来源，对齐测试锁住两边。

## 12. 对应提交

    2225e49 fix: 内部接口默认拒绝并删除冗余登录端点
    7182a64 docs: 标注内部登录端点已删除
    59477b5 chore: 测试夹具移除凭据形态字面量
    8d9cb43 feat: 生产环境自举平台管理员角色
    eb9c234 feat: 管理端服务状态页支持权限不足文案
    5810985 docs: 说明角色自举迁移与开发种子的分工
    4b00ec9 fix: 登录审计记录真实来源地址与客户端
    f56bb4d fix: Webhook 投递前统一校验目标地址
    2d517ee docs: 记录 Webhook 重绑定风险与运维约束
    6a84f89 fix: Stripe 回调签名改为常量时间比较
    ec8b841 fix: 开放用量聚合恢复零用量契约并修正幂等回放
    8b650ed docs: 更新开放用量聚合契约说明
    8283a72 fix: 过期权益不再计入有效集合
    c9362ac test: 补充内部接口默认拒绝的租户服务用例
    bbfd23e refactor: 事件契约对齐真实生产者
    7d8250d fix: 账单与权益消费区分幂等冲突与真实失败
    dddf7d7 refactor: 死信现场改依赖既有事件头
    11fa8fe test: 补充发布确认与信封编解码测试
    cb97788 test: 补充支付与订阅事件发布测试
    cbd7cf3 refactor: 退款成功监听器改用事件类型常量

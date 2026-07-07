# 第 102 步：上线阻断项（P0）修复

上线体检报告 P0 清单共六项，本步全部落地：网关内部令牌启动校验与开放 Key
依赖故障区分、订阅周期日历感知、账单归档价格出账语义、订阅终止事件撤销范围、
前端测试基建与失效断言清理、支付链路 HTTP 集成测试。
每项独立提交，教程按台账子编号对应。

## 1. 网关内部令牌与开放 Key 依赖故障（GW-2）

1. `GatewayStartupGuard` 生产启动校验补 `barezen.security.internal-token` 非空，
   与服务侧 `SecurityStartupGuard` 对齐；缺失直接拒绝启动。
2. `TenantApiKeyVerifier` 不再把下游 403、5xx、超时、连接失败全部折叠成
   「Key 无效」：只有租户服务明确判定 Key 不存在（401/404）才返回空并按 401 处理；
   其余失败抛 `TenantVerifierUnavailableException`，网关返回
   503 `COMMON_SERVICE_UNAVAILABLE` 并记录 warn 日志。
   配置错误或租户服务抖动不再表现为开放 API 静默全挂。
3. 测试：启动守卫缺令牌拒绝启动、完整配置通过；过滤器返回 503 且下游不被调用；
   校验器用 JDK 内置 HttpServer 覆盖 200/404/500/超时/连接拒绝五类行为。
   `docs/API.md` 补充 503 语义。

## 2. 订阅周期日历感知（CS-5）

周期计算原先按 MONTH 30 天、YEAR 365 天顺延，月付周年日逐年漂移。改为：

1. `SubscriptionRules.periodEnd` 按日历推算：月付加自然月、年付加自然年
   （UTC）；月末不足按目标月最后一天截断（1 月 31 日月付，2 月按 28/29 日结束）。
2. 订阅实体落库 `billing_interval` 与 `interval_count`（迁移 V8），
   创建时写入；续费按落库值重新推算，不再按首期时长顺延。
   周期值不反查目录服务：价格归档或目录不可用不影响续费。
3. 固化 30/365 的测试改为断言自然月/自然年，并补月末截断、闰年、
   周年日保持三个用例。教程中无固定 30/365 的残留描述。

## 3. 账单归档价格出账语义（PB-3）

账单监听器对 `created` 与 `renewed` 都放行归档价格，与教程 84
「归档价只对续费放行」表述矛盾。经核对，放行是正确行为：
新购归档价的拦截在结账完成侧（支付成功后价格才被归档的竞态必须照常出账），
监听器不是定价闸门。本步选择保留行为并清理误导实现：

1. `archivedPriceAllowed` 标志与「商品停用跳过出账」死分支删除，
   `SubscriptionInvoiceCommand` 去掉该字段。
2. 日志从「续费沿用已归档价格」改为「价格已归档，按已持有订阅出账」。
3. 教程 84 加注澄清两处表述，指明约束由结账侧保证。

## 4. 订阅终止事件撤销范围（UE-4）

终止事件（canceled/expired/paused）缺 `subscriptionId` 时原先降级为
按客户全量撤销，会把该客户无关订阅的权益一并清掉。改为：
缺 `subscriptionId` 按消息缺陷处理，进死信告警（`AmqpRejectAndDontRequeueException`），
不做全量撤销；撤销只按订阅精确执行。`docs/EVENTS.md` 消费约定强制
终止事件必须携带 `data.subscriptionId`。补两个用例锁住「拒绝 + 不撤销」。

## 5. 前端测试基建与失效断言（FA-4 / FP-3）

1. 已有测试的应用移除 `vitest run --passWithNoTests`：
   admin-console、hosted-checkout、shared-utils。零测试的四个包暂保留豁免。
2. 托管结账页加载状态机抽成纯模块 `checkoutState.ts`：
   会话状态到页面状态（OPEN 可支付、COMPLETED 已完成、其余已过期），
   加载失败映射（404 无效、409 已过期、依赖故障固定文案、其余透出后端信息、
   网络错误通用提示），补 8 个单测覆盖全部分支。
3. 结账冒烟 e2e 清理失效断言：`/checkout` 无 Session 直接进入无效状态，
   只断言「Session 无效或已过期」（原 OR 的「结账环境加载失败」在源码中
   不存在，属幻影分支）；不存在 Session 的用例改用路由 mock 固定返回 404，
   确定性覆盖状态机 404 分支，不再依赖网关是否启动。

## 6. 支付链路 HTTP 集成测试（PB-6）

补 `PaymentApiTest` 五个用例：

1. manual 渠道发起托管支付页返回 400（该渠道不支持）。
2. sync 对 manual 意图保持 REQUIRES_CONFIRMATION。
3. 三个渠道回调验签失败：支付宝 400 failure、微信 401 FAIL、
   Stripe 400 invalid signature，且意图状态不变。
4. Stripe 合法签名回调确认意图成功（测试专用 webhook 密钥）。
5. 签名合法但金额不符返回 409，意图状态不变。

「渠道失败 → FAILED → 重试成功」链路由既有
`retriesFailedRefundThroughProviderQuery` 覆盖；outbox 达到上限放弃由
第 99 步的修复保证。体检复核将 PB-6 降为 low，资金链路测试仍值得补。

## 7. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw verify
    # BUILD SUCCESS，595 个测试，0 失败，2 分 16 秒

各模块实测：gateway 58（+7）、subscription 59（+4）、billing 47（-2 死分支用例）、
entitlement 49（+2）、payment 74（+5）。

    cd frontend
    pnpm -r test        # shared-utils 5、api-client 14、hosted-checkout 8、admin-console 3
    pnpm -r typecheck   # 8 个包全部通过
    pnpm -r build       # 全部应用与文档站构建通过
    pnpm test:e2e       # 8 通过，16 个为「仅限对应项目」的结构性跳过

    cd infrastructure
    BAREZEN_INTERNAL_TOKEN=test BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS=https://app.example.com \
      BAREZEN_SMTP_HOST=smtp.example.com \
      docker compose --profile infra --profile backend \
      -f docker-compose.yml -f docker-compose.prod.yml config >/dev/null
    # 通过

## 8. 设计取舍

1. 依赖故障返回 503 而不是 401：调用方能区分「重试有效」与「换凭据」，
   运维也能从告警区分配置错误与抖动。
2. 订阅周期落库而不是续费时反查目录：价格归档后目录可能不再返回详情，
   续费不能因目录状态失败；首期时长顺延是漂移的根源。
3. 归档价出账放行而不是拦截：拦截意味着已支付的新订阅永远不出账单，
   资金不一致比沿用旧价格严重。
4. 终止事件宁可进死信也不全量撤销：错误撤销不可逆，死信可人工处理。
5. e2e 用路由 mock 固定依赖行为，不依赖「后端恰好没启动」的偶然状态。

## 9. 对应提交

    f5f9329 fix: 网关补内部令牌校验并区分开放 Key 依赖故障
    bca3031 docs: 说明开放 API 依赖故障的 503 语义
    f5475cd fix: 订阅周期改为日历感知推算
    f584a31 fix: 账单出账统一放行已持有订阅的归档价格
    e60ae1a docs: 澄清归档价格出账语义
    ae91d06 fix: 订阅终止事件缺标识时进死信不做全量撤销
    85fa2c7 docs: 强制订阅终止事件必须携带订阅标识
    4f43f0f test: 抽取结账页状态机并补单测
    6f6ed6d chore: 移除已测试包的空测试豁免
    44ee8df test: 结账冒烟改用路由 mock 的确定性断言
    8f811df test: 补支付渠道回调与发起同步的集成测试

# 第 103 步：上线体检 P1 项与遗留验证补充

P0 完成后，按风险顺序处理 P1 清单：路径参数编码、网关启动守卫与构建脚本、
列表分页、日志脱敏与留痕、网关令牌校验单测、开放权益隔离边界、
渠道下单报文转义、支付意图确认窗口、刷新令牌并发、迁移脚本真库验证。
逐项独立提交，教程按台账子编号对应。

## 1. 接口客户端路径参数编码（FP-6）

`api-client` 里 18 处路径参数未编码（产品、套餐、订阅、支付意图、账单、
Webhook、通知）。统一改为 `encodeURIComponent`，防止特殊字符改变路径结构。
查询串里的参数此前已编码，不受影响。

## 2. 网关启动守卫与构建脚本（CF-6 / CF-8）

1. 网关无激活 profile 时原先直接跳过全部生产校验。改为：`api-base` 指向
   非回环地址且认证开启时按生产校验执行，缺配置直接拒绝启动；
   回环地址（测试与本地运行）仍跳过，不破坏本地联调与本机集成测试。
2. `scripts/up.sh` 原先只检查网关 jar，任一服务缺 jar 时容器里是旧产物。
   改为检查网关与全部 `barezen-*-service` 的构建产物，缺任意一个就全量构建。

## 3. 客户列表分页（FA-5）

列表页用「当前页条数 < pageSize」推断下一页，条数整除时翻出空页。
`shared-utils` 新增 `requestPlatformApiPage`：解析响应头
`X-Total-Count` / `X-Page` / `X-Page-Size`，服务端未返回时为 null；
`getCustomers` 返回 `PagedResult`，客户页按总数判定下一页，缺失总数时
仍回退为满页推断。补 3 个单测覆盖头部解析、缺失回退与统一错误。

## 4. 日志脱敏与 4xx 留痕（PC-5 / PC-8）

1. 脱敏正则原先只匹配带引号的键值对，`password=abc` 这类无引号值漏网。
   扩展值模式覆盖无引号值（排除 `bearer` 前缀，避免吞掉 Authorization 头，
   否则 Bearer 令牌会跟着泄漏），补 2 个用例。
2. 全局异常处理器原先只有未知异常写日志，所有 4xx 静默返回。
   业务异常 4xx 记 INFO（状态、错误码、方法、路径），框架类 4xx
   （校验失败、404、405、415、报文不合法）记 DEBUG，不记录请求体与详情值。

## 5. 网关令牌校验器单测（GW-3）

`GatewayJwtVerifier` 增加直接单测 9 个：合法令牌提取调用者、alg=none 拒绝、
签发方不符、受众不符、载荷篡改、过期超窗、时钟偏移内接受、格式不合法、
未配置密钥拒绝一切。

## 6. 开放权益隔离边界（UE-6）

开放权益接口原先没有 API 级隔离测试。补两个用例：
同一客户在两个租户下各有权益时，各租户只能看到自己的行；
过期行与有效行并存时只返回有效行（`X-Total-Count` 同步为 1）。

## 7. 渠道下单报文转义（PB-8）

微信与支付宝的下单报文原先手工拼接，只剔除双引号，描述里的反斜杠会
破坏 JSON 或截断文案。改为 Jackson 序列化（`orderBodyJson` / `bizContent`
改为包内静态方法），并补 4 个用例：引号与反斜杠转义、描述缺省回退。

## 8. 支付意图确认窗口与取消（PB-7）

支付意图原先没有过期/取消机制，待确认状态可被无限期确认。

1. 意图创建时写入 `expiresAt`（30 分钟，与托管结账会话一致），视图返回该字段。
2. `confirm` 与 `initiate` 超过窗口返回 409；新增
   `POST /intents/{id}/cancel`，已取消的请求幂等返回，已成功的支付拒绝取消。
3. `PaymentIntentExpiryScheduler` 每 5 分钟把过期的待确认意图置为 CANCELED。
4. 渠道异步回调**不受**确认窗口限制：渠道已实收，必须入账。
5. 补用例：过期确认拒绝、取消幂等、成功支付拒绝取消、定时回收只动过期行、
   过期后合法签名回调仍入账。`docs/API.md` 同步。

## 9. 刷新令牌并发（SX-7）

补并发用例：同一刷新令牌被 8 个线程同时消费时，依赖条件更新
（`revoked_at` 从 null 抢占）保证恰好一个成功，其余按未认证拒绝，
之后再用该令牌也拒绝。测试在 H2 上跑，验证条件更新的原子性。

## 10. 迁移脚本真库验证（IT-3）

此前测试普遍用 H2 且关闭 Flyway，迁移脚本本身没有覆盖。新增
`IdentityMigrationPostgresIT`（Testcontainers + PostgreSQL 16）：

1. 生产迁移路径（`db/migration`）三个脚本全部应用，`PLATFORM_ADMIN`
   角色、`PLATFORM.SYSTEM.READ` 权限与关联各一条。
2. 重复执行迁移为空操作。
3. 迁移与种子同载时六个脚本全部应用（版本号空间共享）。

注意两点：failsafe 类路径上放的是 Spring Boot 重打包后的 jar，脚本在
`BOOT-INF` 内无法按 classpath 资源扫描，测试用 `filesystem:` 指向源目录；
无 Docker 环境由 `@Testcontainers(disabledWithoutDocker = true)` 自动跳过。

## 11. 空 catch 复核（WN-7）

对通知与 Webhook 服务的全部异常分支做了逐块复核：没有真正的空 catch，
每处都有日志、重抛或按设计返回（如解析辅助方法返回 null）。
该项在此前的可靠性与退款修复中已覆盖，本步不引入改动。

## 12. 验证

后端全量（含 Testcontainers 集成测试）：

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw verify
    # BUILD SUCCESS，622 个单元测试 0 失败，另有 identity 的 2 个
    # PostgreSQL 集成测试，总耗时 2 分 19 秒

本步各模块实测：identity 31 个单元测试 + 2 个 PostgreSQL 集成测试；
payment 84 个测试（含 6 个意图窗口用例与 4 个报文转义用例）；
common-web 22、common-observability 8；gateway 70。

前端：

    cd frontend
    pnpm -r test        # shared-utils 8、api-client 14、admin-console 3、hosted-checkout 8
    pnpm -r typecheck   # 8 个包全部通过
    pnpm -r build       # 全部应用与文档站构建通过
    pnpm test:e2e       # 8 通过，16 个为「仅限对应项目」的结构性跳过

生产编排校验：

    cd infrastructure
    BAREZEN_INTERNAL_TOKEN=test BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS=https://app.example.com \
      BAREZEN_SMTP_HOST=smtp.example.com \
      docker compose --profile infra --profile backend \
      -f docker-compose.yml -f docker-compose.prod.yml config >/dev/null
    # 通过

## 13. 设计取舍

1. 无 profile 时用 `api-base` 是否回环区分本地与真实部署：
   既不破坏本机联调与集成测试，又能在忘设 profile 时兜住生产配置。
2. 分页以响应头总数为准、缺失回退满页推断：服务端一律返回总数，
   兼容旧接口时不至于无法翻页。
3. 支付意图过期但渠道回调照常入账：资金已实际收取，拒绝入账会造成
   账实不符；过期只拦截主动发起与人工确认。
4. 迁移验证用源目录而不是 classpath：failsafe 类路径是重打包 jar，
   与生产镜像的实际加载方式不同，但脚本内容与执行语义一致。
5. 当前 Testcontainers 验证只覆盖 identity 服务；其余服务迁移脚本
   结构相同，后续可按同一模板逐个补齐。

## 14. 对应提交

    12a8863 fix: 接口客户端路径参数统一编码
    88f90b0 fix: 网关无 profile 且指向外部地址时仍执行生产校验
    a23f0b4 fix: 启动脚本检查全部服务构建产物
    22ea757 fix: 客户列表分页改用响应头总数判定下一页
    1df8fbc fix: 日志脱敏覆盖无引号的键值对
    05b999c fix: 4xx 响应在服务端留痕
    11e575d test: 网关令牌校验器补直接单测
    8994c20 test: 开放权益接口补租户隔离与过期边界用例
    c514cb1 fix: 渠道下单报文改用 JSON 序列化转义
    500a745 feat: 支付意图增加确认窗口与取消接口
    0ffb73e docs: 补充支付意图确认窗口与取消接口
    0ce8ec5 test: 补充刷新令牌并发消费用例
    d1300b1 test: 用 Testcontainers 验证身份服务迁移

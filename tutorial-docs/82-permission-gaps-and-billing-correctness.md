# 第 82 步：权限补齐、内部服务鉴权与试用出账修正

本步处理三类正确性问题：内部接口权限注解缺口、服务间调用在开启认证后被拦截，
以及试用订阅被错误地开出「已付款」账单；同时加固用量上报的并发幂等。

## 1. 权限注解补齐

`PermissionInterceptor` 在进程内校验 `@RequiresPermission` 声明的权限点，
此前三个域没有声明：

1. `InternalWebhookController` 七个端点：
   创建端点、停用端点、创建投递、重试投递为 `WEBHOOK.WRITE`；
   端点列表、投递列表、投递详情为 `WEBHOOK.READ`。
2. `InternalIdentityController` 用户与 RBAC 维护接口：
   用户创建/查询/角色分配/登录记录为 `IDENTITY.USER.WRITE`；
   角色创建、权限点创建/查询、角色权限查询/替换为 `IDENTITY.RBAC.WRITE`。
   `POST /authenticate` 保持开放，网关在登录时不会携带权限头。
   （第 101 步已删除该端点，内部接口改为默认拒绝。）
3. `InternalSubscriptionController` 的 `process-due` 与 `expire`
   为 `SUBSCRIPTION.WRITE`；调度器直接调用服务方法，不走 HTTP。

## 2. 内部服务鉴权

开启认证后，服务之间的直接调用（例如 billing 调 catalog、subscription 调
payment）不经过网关，没有 `X-BareZen-Permissions` 头，会被拦截器拒绝。

修复方式：

1. `PermissionInterceptor` 增加内部令牌头 `X-BareZen-Internal-Token`：
   令牌匹配时跳过权限点校验；未配置令牌时不放行。
2. 令牌来自 `barezen.security.internal-token`，环境变量 `BAREZEN_INTERNAL_TOKEN`。
3. 内部客户端统一添加该头：
   - billing `CatalogClientConfiguration`
   - subscription `RestClientFactory`（catalog 与 payment 两个客户端）
   - notification `CustomerClientConfiguration`
4. 各服务 `application.yml` 增加 `internal-token: ${BAREZEN_INTERNAL_TOKEN:}`，
   `docker-compose.yml` 为每个服务传入同一环境变量。

生产必须为所有服务设置同一个非空令牌；dev 关闭认证时令牌可留空。

## 3. 试用不出账

`SubscriptionInvoiceService` 原先对所有订阅创建/续费事件生成账单并直接
`markPaid`。试用订阅尚未收款，因此会出现「未收钱但账单已付」。

修复方式：

1. `SubscriptionInvoiceCommand` 增加 `trial` 标记。
2. `SubscriptionInvoiceListener` 读取事件 `data.status`，
   `TRIALING` 时传 `trial=true`。
3. `SubscriptionInvoiceService` 对试用命令直接返回空，不创建账单。

试用结束后的续费事件状态为 ACTIVE/PAST_DUE，按正常路径出账。

## 4. 用量并发幂等

同一幂等键并发上报时，先查后插存在竞态，唯一索引会抛
`DataIntegrityViolationException`，此前会变成 500。

修复方式：保存后立即 `flush`，捕获唯一键冲突并返回 409
`COMMON_CONFLICT`，提示幂等键已被使用。客户端可用同一幂等键重试，
此时先查命中已有事件并按幂等成功返回。

## 5. 测试

1. `PermissionInterceptorTest` 新增 2 个用例：内部令牌匹配放行、错误令牌拒绝。
2. `SubscriptionInvoiceServiceTest` 新增 `skipsTrialSubscription`：
   试用命令不访问目录、不创建账单。
3. 既有账单、订阅、用量、Webhook、Identity 用例全部通过。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"

    ./mvnw -pl backend/platform/barezen-common-web -am test
    ./mvnw -pl backend/services/barezen-billing-service -am test
    ./mvnw verify

## 7. 预期输出

全量 443 个测试通过。

## 8. 手工验证

1. 开启认证（`BAREZEN_SECURITY_AUTH_ENABLED=true`）并设置内部令牌后，
   服务间结账与账单链路正常；不带内部令牌直接调用带注解的内部接口返回 403。
2. 携带正确权限头经网关访问内部接口返回 200；缺少权限返回 403。
3. `trial=true` 完成结账后查询账单：无新账单；试用结束后续费生成账单。
4. 同一计量项同一幂等键并发上报：一个成功、其余 409，聚合只计一次。

## 9. 设计取舍

1. 静态共享令牌而不是 mTLS 或服务网格：实现简单，满足容器网络内的服务间调用；
   后续可替换为短期服务令牌。
2. 试用不生成账单，而不是生成 0 元账单：0 元账单会污染对账与税务逻辑。
3. 并发冲突返回 409 而不是静默返回已有事件：在事务失败后重新读取并不可靠，
   交给调用方用同一幂等键重试更安全。
4. 权限注解覆盖管理维护接口，认证入口保持开放，避免登录链路被自身拦截。

## 10. 对应提交

    be43a78 fix: 补齐内部接口权限与内部服务鉴权
    2f918f9 fix: 试用订阅不再生成已付账单
    36b2df6 fix: 用量上报并发冲突返回 409

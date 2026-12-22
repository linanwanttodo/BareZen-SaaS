# 安全说明

## 1. 边界

1. 只有网关发布到宿主机，业务服务端口不映射。
2. 网关只接受显式路由，不启用服务发现动态代理。
3. `/internal-api/**` 没有网关路由，只在容器网络内可达。
4. 管理端与控制台前缀由网关校验访问令牌；开放接口校验 API Key 与请求签名。
5. 调用者头 `X-BareZen-User-Id`、`X-BareZen-Roles`、`X-BareZen-Permissions`
   在校验后重写，客户端伪造会被移除。
6. 服务间调用使用内部令牌头 `X-BareZen-Internal-Token`；
   令牌经 `BAREZEN_INTERNAL_TOKEN` 配置，未配置时不发送也不放行。

## 2. 认证

1. 登录返回访问令牌与刷新令牌；访问令牌默认 15 分钟，刷新令牌默认 30 天。
2. 刷新令牌为随机值，数据库只保存 SHA-256 哈希；刷新时轮换，旧令牌立即失效。
3. 登出撤销刷新令牌，重复调用幂等。
4. 密码使用 BCrypt 保存，按 UTF-8 字节数限制在 72 字节内。
5. 登录失败统一返回 401，不区分邮箱不存在与密码错误。
6. 公开注册创建 PENDING_VERIFICATION 用户，需邮箱验证后才能登录。验证令牌为
   32 字节随机值，数据库只保存 SHA-256 哈希，有效期 24 小时，一次性消费；
   验证邮件由通知服务的 `identity-email-verification` 模板发送。注册响应固定，
   不透露邮箱是否已存在；重复注册待验证邮箱会作废旧令牌并重新发送。
7. 浏览器会话保存在各自标签页的 sessionStorage；多标签页续期通过跨标签页锁
   串行化，续期结果仅以旧刷新令牌匹配、在 localStorage 短暂共享 10 秒后失效，
   避免复制标签页并发使用同一个单次刷新令牌；401 续期后的重试使用新访问令牌。

### 2.1 开放 API 签名

1. 创建应用与轮换 Key 时返回一次 API Key 与签名密钥；数据库只保存 Key 的
   SHA-256 哈希，签名密钥需要参与 HMAC，数据库以 AES-256-GCM 密文保存
   （`BAREZEN_TENANT_API_SECRET_ENCRYPTION_KEY` 为主密钥，非 dev 必填，存量明文启动回填）。
   网关验签专用内部接口挂在 `/internal-api/v1/open-api-applications/verify`，
   不暴露在 `/admin-api/v1/tenants/**` 管理路由下，且必须携带内部令牌。
2. 新应用的每次开放 API 请求必须携带 `X-BareZen-Timestamp`、
   `X-BareZen-Nonce`、`X-BareZen-Signature`。签名串为：
   `METHOD\nPATH\nTIMESTAMP\nNONCE\nSHA256(BODY)`，使用签名密钥做
   HMAC-SHA-256。
3. 时间戳只接受前后 300 秒；Nonce 为 8 到 64 位字母、数字、下划线或连字符，
   同一应用 600 秒内只能使用一次；请求体上限 1 MB。
4. 签名缺失、格式错误、时间戳过期、Nonce 重放或摘要不匹配统一返回 401。
5. 旧应用没有签名密钥时仍只按 API Key 认证；轮换 Key 后自动要求签名。

## 3. 启动守卫

非 dev 环境启动时校验：

1. `barezen.security.authentication-enabled=true`。
2. CORS 白名单非空且不含通配符。
3. 网关 JWT 密钥已配置且不少于 32 字节。
4. 对外 API 与文档地址不是回环地址。

同时激活 `prod` 与 `dev` 时按生产校验，避免 dev 覆盖生产开关。

## 4. 传输与响应

1. 生产必须通过 HTTPS 终止在反向代理或负载均衡。
2. 统一错误响应只包含错误码、消息、链路标识与时间，不返回堆栈、SQL 或内部地址。
3. 网关对路由不存在与下游不可用返回统一结构。
4. 4xx/5xx 响应不包含凭据或渠道响应体。

## 5. 数据保护

1. 日志脱敏密码、令牌、JDBC 连接串与卡号字段。
2. 应用签名密钥与 Webhook 端点密钥在响应中只返回一次或掩码，数据库中均经
   AES-256-GCM 加密保存（主密钥分别由 `BAREZEN_TENANT_API_SECRET_ENCRYPTION_KEY`
   与 `BAREZEN_WEBHOOK_SECRET_ENCRYPTION_KEY` 注入，非 dev 环境必填，存量明文启动回填）；
   通知日志只记录模板编码与掩码邮箱。
3. 支付事件不包含卡号、CVV 或完整个人敏感信息。
4. 演示种子只在 dev 加载，生产不会出现公开默认账号。

## 6. Webhook 安全

1. 默认拒绝 localhost、回环、链路本地、私网与 IPv6 唯一本地（fc00::/7）目标；
   主机名解析结果任一命中即拒绝，可通过 `barezen.webhook.allow-private-targets` 放开。
2. 地址校验通过 Apache HttpClient 的自定义 DNS 解析器在**建连时**执行：
   解析与连接使用同一次解析结果，DNS 重绑定无法把已校验的公网地址换成内网地址；
   重定向与自动重试关闭，避免二次连接绕过校验。生产环境仍建议以下出站约束
   （纵深防御）：
   - Webhook 出站只允许 443/80 端口，网络出口禁止访问容器网络与内网网段；
   - 生产集群内不部署内网 DNS 记录供 Webhook 域名解析。
3. 签名使用 HMAC-SHA-256，覆盖时间戳、事件 ID、事件类型与 payload。
4. 接收方必须校验签名与时间窗，拒绝过期请求。
5. 失败投递按退避重试，超过上限进入 `EXHAUSTED` 或死信队列。

## 7. 权限与登录保护

1. 权限点、角色权限与登录记录由 identity 服务维护：
   - `POST /internal-api/v1/identity/permissions` 创建权限点，编码全大写点分。
   - `GET/POST /internal-api/v1/identity/roles/{code}/permissions` 查询或整体替换角色权限。
   - `GET /internal-api/v1/identity/users/{id}/login-records` 查询最近登录记录。
2. 同一邮箱 10 分钟内失败 5 次后锁定 15 分钟，锁定期间登录返回
   `COMMON_UNAUTHORIZED`（文案与密码错误不同），阈值可经
   `barezen.identity.login-guard.*` 配置调整。
3. 登录尝试（成功、密码错误、锁定、禁用）都写入 `login_records`，
   按邮箱而不是用户 ID 计数，未注册邮箱同样计数，避免用户名枚举。
4. 网关以直连对端地址重写 `X-Forwarded-For` 并丢弃客户端伪造值，身份服务据此
   记录登录来源。部署在七层负载均衡之后时，把负载均衡地址配置到
   `barezen.gateway.client-address.trusted-proxies`（逗号分隔）；只有受信代理
   转发的第一个 `X-Forwarded-For` 值会被采用，且必须是合法 IP 字面量。
   未配置受信代理时记录的是负载均衡地址。
5. 手工支付渠道在生产 profile 默认关闭（`barezen.payments.manual.enabled=false`）。
6. 各服务内部控制方法用 `@RequiresPermission` 声明权限点，`PermissionInterceptor`
   校验网关写入的 `X-BareZen-Permissions`；认证关闭（dev）时跳过校验。
7. 内部服务互调携带 `X-BareZen-Internal-Token`：令牌匹配时跳过权限点校验，
   避免开启认证后服务间调用被拒绝。生产必须设置同一令牌。

## 8. 已知风险

1. 本地开发使用仓库外 `.env` 中的开发口令与关闭的 Nacos 认证，只允许在隔离环境运行。
   dev profile 不再内置 JWT 签名密钥，本地启动同样需要 `.env` 中的 `BAREZEN_JWT_SECRET`。
2. Webhook 仍允许 http（签名不加密传输内容），生产端点应使用 https。
   DNS 重绑定已在建连解析器中关闭（第 6 节），不再依赖运维约束兜底。
3. 租户级授权默认关闭，需要显式设置 `barezen.tenant-scope.enforcement-enabled=true`
   （生产覆盖文件已强制开启）。开启后非管理员只能访问自己所属的租户，跨租户返回 404。
   查询参数与任意 `.../tenants/{id}` 路径段都参与校验，两者不一致返回 400；
   权益授予要求两者一致。目录、支付意图与退款、账单、客户、结账会话、订阅、
   计量项与用量事件、功能项与权益、Webhook 端点与投递、通知消息都会在服务内
   按资源归属再次校验；按客户或端点列表过滤不可见记录。租户成员与开发者应用
   等路径同时含租户 ID 的接口依赖路径级校验。
4. 没有验证码与登录/注册的基于 IP 的限流；登录锁定只按邮箱计数。
   开放 API 已有地址与应用两级限流。
5. 内部令牌为静态共享密钥，没有轮换机制；服务间调用信任容器网络。
   网关只在受信代理列表命中时采信 `X-Forwarded-For`，并取最后一跳：
   追加式代理左侧条目可被客户端伪造。
6. 网关限流与 nonce 去重通过 `BAREZEN_REDIS_URL` 接入 Redis 共享存储
   （compose 默认注入，生产覆盖文件要求访问密码）；未配置时退回单实例内存实现，
   多网关实例部署必须配置 Redis 才能得到全局配额与重放防护。
7. 开放 API 应用签名密钥与 Webhook 端点密钥已改为 AES-256-GCM 静态加密（见第 5 节），
   主密钥由环境注入且不落库；主密钥丢失将无法解密存量密钥，需纳入密钥管理并做好备份。
8. 限流计数使用 Lua 原子 INCR+EXPIRE；Redis 故障时限流退回单实例内存滑动窗口，
   超限仍拒绝，恢复后配额重新收敛。nonce 去重在 Redis 故障时退回单实例内存，
   重放防护与配额范围降为单实例但不整体放行。
9. 内部客户端（订阅、账单、通知、租户、身份）均已透传 `traceparent`；
   新增客户端需接入公共 `TracePropagationInterceptor`。
10. 仪表盘的已收金额与账单、支付趋势按币种拆分展示，不再只统计 CNY。

## 9. 租户级授权

1. 网关完成令牌校验后写入 `X-BareZen-User-Id`、`X-BareZen-Roles`、
   `X-BareZen-Permissions`，并移除客户端伪造的同名头。
2. 权限点拦截器校验功能权限；租户授权拦截器在此之后校验目标租户归属。
3. 全局角色 `ADMIN` 与 `PLATFORM_ADMIN` 是平台管理员，可访问任意租户；
   租户成员角色 OWNER / ADMIN 只在租户服务内用于成员管理，不赋予跨租户访问权。
   其他调用者必须是目标租户成员。
4. 成员关系由租户服务的内部接口提供，明确不存在按非成员处理，依赖不可用返回 503。
5. 租户成员管理（添加、调整角色、移除）要求调用者是平台管理员或本租户
   ACTIVE 的 OWNER/ADMIN；OWNER 的授予、降级与移除只允许平台管理员或 OWNER。

## 10. 报告问题

安全问题不要提交公开 Issue。请通过仓库维护者提供的私有渠道报告，
并提供复现步骤、影响范围与版本信息。

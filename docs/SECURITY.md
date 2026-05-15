# 安全说明

## 1. 边界

1. 只有网关发布到宿主机，业务服务端口不映射。
2. 网关只接受显式路由，不启用服务发现动态代理。
3. `/internal-api/**` 没有网关路由，只在容器网络内可达。
4. 管理端、控制台与开放接口前缀由网关统一校验访问令牌。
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
2. Webhook 端点密钥在响应中掩码；通知日志只记录模板编码与掩码邮箱。
3. 支付事件不包含卡号、CVV 或完整个人敏感信息。
4. 演示种子只在 dev 加载，生产不会出现公开默认账号。

## 6. Webhook 安全

1. 默认拒绝 localhost、回环、链路本地与私网目标，可通过配置放开。
2. 签名使用 HMAC-SHA256，覆盖时间戳、事件 ID、事件类型与 payload。
3. 接收方必须校验签名与时间窗，拒绝过期请求。
4. 失败投递按退避重试，超过上限进入 `EXHAUSTED` 或死信队列。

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
4. 手工支付渠道在生产 profile 默认关闭（`barezen.payments.manual.enabled=false`）。
5. 各服务内部控制方法用 `@RequiresPermission` 声明权限点，`PermissionInterceptor`
   校验网关写入的 `X-BareZen-Permissions`；认证关闭（dev）时跳过校验。
6. 内部服务互调携带 `X-BareZen-Internal-Token`：令牌匹配时跳过权限点校验，
   避免开启认证后服务间调用被拒绝。生产必须设置同一令牌。

## 8. 已知风险

1. 本地开发使用仓库外 `.env` 中的开发口令与关闭的 Nacos 认证，只允许在隔离环境运行。
2. Webhook 仍允许 http，私网校验与连接解析之间存在 DNS 重绑定窗口。
3. 内部接口没有统一租户过滤，安全依赖容器网络隔离。
4. 没有验证码与基于 IP 的限流；登录锁定只按邮箱计数。
5. 内部令牌为静态共享密钥，没有轮换机制；服务间调用信任容器网络。

## 9. 报告问题

安全问题不要提交公开 Issue。请通过仓库维护者提供的私有渠道报告，
并提供复现步骤、影响范围与版本信息。
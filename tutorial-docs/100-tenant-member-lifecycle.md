# 第 100 步：租户成员生命周期

第 91 步做了成员列表与添加，但只能写入：写坏了一行没法改，也没法删；
添加成员时又接受任意 UUID，不校验用户是否真实存在。
本步把成员做成完整生命周期：存在性校验、角色调整、移除，
并顺手修掉容器部署里跨服务调用地址缺失的问题。

## 1. 添加成员前校验用户存在

`addMember` 原先只查 `tenant_members` 唯一键，任意 UUID 都能写进去。
新增 `IdentityUserClient`：

1. 调用 `GET /internal-api/v1/identity/users/{id}`，携带内部令牌。
2. 用户不存在返回 404，映射成租户服务的 `COMMON_NOT_FOUND`。
3. 身份服务超时或 5xx 时抛 `COMMON_SERVICE_UNAVAILABLE`，
   不把不存在的用户写进租户——宁可失败也不能放行。
4. 连接超时 2 秒、读取超时 5 秒，与订阅服务的客户查询客户端一致。

响应只取 `data` 里的 `id` 与 `status`，其余字段用
`@JsonIgnoreProperties(ignoreUnknown = true)` 容忍，
避免身份服务加字段后这里反序列化失败。

校验顺序放在本地校验之后：先判空、先解析角色，再发外部请求，
无效参数不必为一次网络调用买单。

## 2. 角色调整与移除

两个内部端点：

| 方法 | 路径 | 权限 |
|---|---|---|
| PATCH | `/internal-api/v1/tenants/{id}/members/{memberId}/role` | `TENANT.WRITE` |
| DELETE | `/internal-api/v1/tenants/{id}/members/{memberId}` | `TENANT.WRITE` |

共同约束：**租户必须保留一名 OWNER**。
OWNER 降级或移除时统计该租户的 OWNER 数量，只剩一名则拒绝。
否则管理员把最后一个 OWNER 降级后，没有任何人还能管理该租户。

成员按 `memberId` 定位并校验属于该租户，跨租户访问按成员不存在处理，
避免枚举。

## 3. 管理端

1. `api-client` 增加 `changeTenantMemberRole` 与 `removeTenantMember`。
2. 成员表角色列改为下拉框，切换即调用 PATCH。
3. 操作列增加「移除」，走与停用应用相同的 `confirmThen` 确认。
4. 错误提示沿用 `PlatformApiError.message`，不吞掉后端文案。

## 4. 容器部署的跨服务地址

之前 compose 里没有任何客户端地址配置，各服务只能用代码里的本地默认值
（`127.0.0.1:8083` 之类），容器内指向自己而不是目标服务，
跨服务调用在编排里必然失败。补齐五个地址：

| 变量 | 取值 |
|---|---|
| `BAREZEN_CLIENTS_IDENTITY_BASE_URL` | `http://identity-service:8080` |
| `BAREZEN_CLIENTS_CATALOG_BASE_URL` | `http://catalog-service:8080` |
| `BAREZEN_CLIENTS_PAYMENT_BASE_URL` | `http://payment-service:8080` |
| `BAREZEN_CLIENTS_SUBSCRIPTION_BASE_URL` | `http://subscription-service:8080` |

`docs/DEPLOYMENT.md` 的环境变量表同步补齐。

## 5. 文档

`docs/API.md` 补三处与实现不符或缺失的条目：

1. 成员角色调整与移除两个新端点。
2. 价格归档、生效价格查询、结账详情三个目录端点。
3. 价格路径参数名统一为 `planId`、`priceId`，与控制器一致。

## 6. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-tenant-service -am test

    cd infrastructure
    BAREZEN_INTERNAL_TOKEN=x BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS=https://app.example.com \
      BAREZEN_SMTP_HOST=smtp.example.com \
      docker compose --profile infra --profile backend \
      -f docker-compose.yml -f docker-compose.prod.yml config >/dev/null

    cd ../frontend
    pnpm typecheck && pnpm build

租户服务 31 个测试通过；合并后的编排包含 5 个跨服务地址；
前端四个应用类型检查与构建通过。

## 7. 设计取舍

1. 调用身份服务而不是在租户库建外键，保持服务间按值引用，
   与现有 `tenant_members.user_id` 设计一致。
2. 身份服务不可用时返回 503 而不是静默跳过校验。
   跨库引用一旦放行就无法回查，代价比一次失败请求大得多。
3. 保留最后一名 OWNER 的约束放在服务层而不是数据库触发器，
   便于统一走 `INVALID_ARGUMENT` 错误契约，也不引入数据库方言。
4. 角色下拉直接提交，不做单独的编辑弹窗，成员数很少，
   少一层交互比多一层控件更清楚。

## 8. 对应提交

    f727033 feat: 租户成员支持校验用户、调整角色与移除
    a78b4d8 feat: 管理端支持调整成员角色与移除成员
    183737d fix: 补齐容器部署的跨服务调用地址
    50869de docs: 补齐价格归档与结账详情接口

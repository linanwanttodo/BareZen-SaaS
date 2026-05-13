# 第 78 步：内部接口按权限点校验

第 77 步让 JWT 携带权限、网关透传权限头。本步把校验落到各服务的内部接口上：
管理端写操作需要对应 `*.WRITE` 权限，读操作需要 `*.READ`，退款需要 `PAYMENT.REFUND`。

## 1. 公共拦截器

`barezen-common-web` 新增两个类型：

### 1.1 注解

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    public @interface RequiresPermission {
        String[] value();
    }

标注方法声明所需权限，全部满足才放行。

### 1.2 拦截器

    @Component
    public class PermissionInterceptor implements HandlerInterceptor {
        // 认证关闭（dev）时跳过校验
        // 读取 X-BareZen-Permissions 头，逗号分隔，大小写不敏感
        // 缺少任一所需权限抛 COMMON_FORBIDDEN
    }

自动配置把拦截器注册进所有引入 common-web 的服务：

    registry.addInterceptor(permissionInterceptor);

规则：

1. 头由网关写入并清理伪造值，服务端可信任。
2. `barezen.security.authentication-enabled=false`（仅 dev）时跳过校验，
   本地开发不受影响。
3. 未标注的方法不校验，回调等渠道入口保持原行为。

## 2. 各服务权限映射

| 服务 | 写操作 | 读操作 | 特殊 |
|---|---|---|---|
| tenant | TENANT.WRITE（创建、成员、应用、轮换、停用） | TENANT.READ | |
| catalog | CATALOG.WRITE（产品、套餐、价格） | CATALOG.READ | |
| subscription | SUBSCRIPTION.WRITE（客户、结账、取消、续费、恢复） | SUBSCRIPTION.READ | |
| payment | PAYMENT.WRITE（创建、发起、同步、确认） | PAYMENT.READ | PAYMENT.REFUND（退款、重试） |
| billing | BILLING.WRITE（建单、明细、定稿、付款、作废） | BILLING.READ | |
| usage | USAGE.WRITE（计量项、事件上报） | USAGE.READ（查询、聚合） | |
| entitlement | ENTITLEMENT.WRITE（特性、绑定、授权、扣减） | ENTITLEMENT.READ（查询、检查） | |
| notification | NOTIFICATION.WRITE（模板、消息、发送） | NOTIFICATION.READ（查询） | |

支付回调三个端点不加注解：渠道服务器没有用户令牌，安全性由验签保证。

## 3. 测试

`PermissionInterceptorTest` 7 个用例：

1. 头包含全部所需权限放行。
2. 缺少权限抛 `COMMON_FORBIDDEN`。
3. 头缺失拒绝。
4. 认证关闭跳过。
5. 未标注方法跳过。
6. 小写头归一化后放行。
7. 多权限注解全部满足才放行。

各服务既有测试全部通过（测试 profile 认证关闭，拦截器跳过）。

## 4. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw verify

## 5. 预期输出

全量 418 个测试通过（新增 7 个拦截器用例）。

## 6. 手工验证

1. 以认证关闭的 dev 启动所有服务，管理后台全部操作正常（跳过校验）。
2. 以 `SPRING_PROFILES_ACTIVE=prod` 且注入权限头启动某服务，
   携带不含 `TENANT.WRITE` 的权限头调用创建租户接口，返回 403。
3. 携带 `TENANT.WRITE` 权限头调用创建租户接口，返回 200。
4. 无权限头调用受保护接口，返回 403。

## 7. 设计取舍

1. 方法级注解而不是 URL 前缀规则。权限与业务动作一一对应，注解直观且难漏。
2. 拦截器而不是 Spring Security。内部接口只有权限一件事，
   引入完整 Security 栈过重；异常统一走 GlobalExceptionHandler。
3. 认证关闭跳过校验。dev 本地开发不要求带权限头，
   强制校验在网关启用认证后的生产链路生效。
4. 退款单独权限点。退款是资金操作，与普通写操作分开授权。

## 8. 对应提交

    7d88177 feat: 内部接口按权限点校验

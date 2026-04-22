# 第 69 步：网关生产环境判定与跨域配置修正

本步修正四个网关问题：

1. `prod,dev` 同时激活时，服务状态接口按开发环境无条件放行。
2. 管理员角色判断使用 `ADMIN`，与设计文档要求的 `PLATFORM_ADMIN` 不一致。
3. CORS 不允许 `X-Api-Key`，也不暴露分页响应头，浏览器无法使用开放 API。
4. 开放账单、用量、权益三个路由的本地默认端口写错。

同时补上开放 API 调用方头清理与对应测试。

## 1. 问题一：prod,dev 同时激活

原实现：

    private boolean isDevProfile() {
        for (String profile : environment.getActiveProfiles()) {
            if (profile.equalsIgnoreCase("dev")) {
                return true;
            }
        }
        return false;
    }

只要激活列表里出现 `dev` 就返回 true。生产启动守卫却只在“唯一 profile 是 dev”时按开发处理，
两者判定不一致。当运维同时激活 `prod,dev` 时，守卫按生产校验配置，状态接口却按开发放行，
未认证客户端可以读取全部服务状态。

修正后：

    private boolean isDevProfile() {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length == 0) {
            return false;
        }
        for (String profile : profiles) {
            if (!DEV_PROFILE.equalsIgnoreCase(profile)) {
                return false;
            }
        }
        return true;
    }

规则改为：只有全部激活 profile 都是 `dev` 才算开发环境；没有激活 profile 时按生产处理。
`prod,dev`、`test,dev`、`prod` 都走生产分支。

环境标识也同步修正：

    private String activeProfile() {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length == 0) {
            return "default";
        }
        for (String profile : profiles) {
            if (!DEV_PROFILE.equalsIgnoreCase(profile)) {
                return profile;
            }
        }
        return DEV_PROFILE;
    }

`prod,dev` 下 `/platform-api/v1/system/environment` 返回 `prod`，不再误报 `dev`。

## 2. 问题二：管理员角色名

设计文档规定生产环境服务状态接口要求 `PLATFORM_ADMIN`，代码却判断 `ADMIN`。
本步统一为 `PLATFORM_ADMIN`：

    boolean admin = List.of(roles.split(",")).stream()
            .map(String::trim)
            .anyMatch(PLATFORM_ADMIN_ROLE::equalsIgnoreCase);

注意角色头由网关自身在令牌校验通过后写入，并先移除客户端伪造的同名头，
因此控制器读取的 `X-BareZen-Roles` 可信。认证关闭时该头会被清理，角色为空，生产分支返回 403。

访问规则：

| 激活 profile | 认证 | 角色 | 结果 |
|---|---|---|---|
| 仅 dev | 任意 | 任意 | 允许 |
| prod,dev | 开启 | 无 | 403 |
| prod,dev | 开启 | PLATFORM_ADMIN | 允许 |
| prod,dev | 开启 | ADMIN | 403 |
| prod,dev | 关闭 | 任意 | 403 |
| 无 profile | 开启 | 无 | 403 |

## 3. 问题三：CORS 头白名单

原配置：

    config.setAllowedHeaders(List.of(
            "Authorization", "Content-Type", "X-Request-Id", "traceparent"));
    config.setExposedHeaders(List.of("X-Request-Id", "traceparent"));

开放 API 文档允许使用 `X-Api-Key`，分页接口返回三个分页响应头。
浏览器跨域调用时，前者会在预检阶段被拒绝，后者无法被前端 JavaScript 读取。

修正后：

    config.setAllowedHeaders(List.of(
            "Authorization", "Content-Type", "X-Api-Key",
            "X-Request-Id", "traceparent"));
    config.setExposedHeaders(List.of(
            "X-Request-Id", "traceparent",
            "X-Total-Count", "X-Page", "X-Page-Size"));

仍然禁止来源通配符，凭证模式保持不变。

## 4. 问题四：本地默认端口

开放路由与管理路由对同一服务使用了不同的回环默认端口：

| 服务 | 原开放默认 | 管理默认 | 修正后 |
|---|---:|---:|---:|
| billing | 8087 | 8086 | 8086 |
| usage | 8086 | 8087 | 8087 |
| entitlement | 8089 | 8088 | 8088 |

Compose 中由环境变量覆盖，所以容器部署不受影响；直接本地启动网关且未注入
`BAREZEN_*_URI` 时，开放账单、用量、权益会打到错误服务。修正后每个服务只有一个默认端口：

    identity 8081  tenant 8082  catalog 8083  subscription 8084
    payment 8085   billing 8086 usage 8087    entitlement 8088
    webhook 8089   notification 8090

## 5. 开放 API 调用方头清理

原实现只清理 `X-BareZen-Tenant-Id` 与 `X-BareZen-Application-Id`，
客户端伪造的 `X-BareZen-User-Id`、`X-BareZen-Roles` 会原样进入下游。

修正后统一清理四个头，再写入 API Key 解析出的租户与应用：

    headers.remove(USER_HEADER);
    headers.remove(ROLES_HEADER);
    headers.remove("X-BareZen-Tenant-Id");
    headers.remove("X-BareZen-Application-Id");
    headers.set("X-BareZen-Tenant-Id", identity.tenantId().toString());
    headers.set("X-BareZen-Application-Id", identity.applicationId().toString());

## 6. 测试

新增或修改：

    backend/gateway/barezen-gateway/src/test/java/.../platform/SystemControllerTest.java
    backend/gateway/barezen-gateway/src/test/java/.../status/ServiceStatusProbeTest.java
    backend/gateway/barezen-gateway/src/test/java/.../cors/CorsConfigurationTest.java
    backend/gateway/barezen-gateway/src/test/java/.../security/GatewayAuthFilterTest.java

覆盖点：

1. 仅 dev 无角色允许。
2. `prod,dev` 无角色拒绝。
3. `prod,dev` 加 `PLATFORM_ADMIN` 允许。
4. `prod,dev` 加 `ADMIN` 拒绝。
5. 认证关闭时拒绝。
6. 无 profile 拒绝。
7. 环境标识返回 `prod`。
8. CORS 允许 `X-Api-Key`，暴露三个分页头。
9. 服务状态探测用本机 HTTP 桩验证 UP、DOWN、UNKNOWN，不再访问 10.0.0.1。
10. 开放 API 伪造用户、角色、租户头被清理。
11. 限流第二次请求返回 429 且 `Retry-After: 60`。
12. 过期令牌返回 401。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl :barezen-gateway -am test

## 8. 预期输出

网关模块 41 个测试通过，0 失败。

    gateway tests=41
    failures=0

启动日志中，`prod` 相关用例会打印配置不完整错误，这是启动守卫测试的预期输出，不是测试失败。

## 9. 手工验证

1. 仅以 dev 启动网关，访问 `/platform-api/v1/system/services`，返回 200。
2. 以 `prod,dev` 启动并关闭认证，同一接口返回 403。
3. 以 `prod,dev` 启动并开启认证，无令牌返回 401，`ADMIN` 令牌返回 403，
   `PLATFORM_ADMIN` 令牌返回 200。
4. 访问 `/platform-api/v1/system/environment`，`environment` 为 `prod`。
5. 浏览器预检 `OPTIONS /open-api/v1/me`，请求头包含 `X-Api-Key` 时通过。
6. 开放分页接口响应中可读取 `X-Total-Count`、`X-Page`、`X-Page-Size`。
7. 本地不注入 URI 启动网关，开放账单、用量、权益分别命中 8086、8087、8088。

## 10. 设计取舍

1. 采用“全部 profile 都是 dev 才算 dev”的白名单规则，而不是“出现 prod 就拒绝”，
   这样 `dev,local` 之类纯开发组合仍然可用。
2. 无 profile 按生产处理，避免默认启动时放松限制。
3. 角色只认 `PLATFORM_ADMIN`，不再兼容 `ADMIN`。当前仓库没有种子管理员角色，
   不存在存量数据兼容问题；后续 RBAC 步骤会统一角色与权限点。
4. CORS 仍要求显式来源白名单，不因为增加 API Key 头而放开来源。
5. 服务状态测试改为本机 HTTP 桩，避免 CI 依赖外网地址与不可控超时。

## 11. 对应提交

    b59079b fix: 修正网关生产环境判定与跨域配置

# 第 77 步：JWT 携带权限点与网关强制校验

第 75 步只完成了权限点的数据模型与维护接口。本步把权限贯穿到运行时：
登录签发的 JWT 携带权限集合，网关校验令牌后把权限传给下游，
平台状态接口按权限强制校验。

## 1. JWT 增加 perms 声明

`JwtService.issue` 签名从 `(userId, roles)` 扩展为 `(userId, roles, permissions)`：

    claims.put("roles", safeRoles);
    claims.put("perms", safePermissions);

规则：

1. 权限集合去重、按编码排序后写入，保证同一授权集合生成稳定字节。
2. 解析时 `perms` 缺省视为空集合，兼容第 76 步之前签发的旧令牌；
   存在但格式错误（非数组、含非字符串元素）视为未认证。
3. `JwtClaims` 新增 `permissions` 字段。

身份服务签发令牌时从角色权限关联汇总：

    List<String> permissions = rbacService.permissionsOfRoles(roles)
            .stream().sorted().toList();

dev 环境种子把 20 个权限点全部绑定给 ADMIN，所以演示账号的令牌包含全部权限。

## 2. 网关透传权限头

`GatewayJwtVerifier.Caller` 增加 `permissions` 字段，解析自 `perms` 声明。
`GatewayAuthFilter` 校验通过后：

    headers.set(PERMISSIONS_HEADER, String.join(",", caller.permissions()));

头名为 `X-BareZen-Permissions`，与 `X-BareZen-User-Id`、`X-BareZen-Roles` 同批处理：

1. 令牌校验成功时先移除客户端伪造的同名头再写入真实值。
2. 无需认证的路径与开放 API 分支同样清理该头，伪造值不会进入下游。

## 3. 平台状态接口按权限校验

`SystemController` 的访问规则更新为：

| 环境 | 角色 | 权限 | 结果 |
|---|---|---|---|
| 仅 dev | 任意 | 任意 | 允许 |
| 非 dev | PLATFORM_ADMIN | PLATFORM.SYSTEM.READ | 允许 |
| 非 dev | PLATFORM_ADMIN | 无或不含该权限 | 403 |
| 非 dev | 其他角色 | 任意 | 403 |
| 非 dev | 无角色 | 任意 | 403 |

权限编码为 `PLATFORM.SYSTEM.READ`，与第 75 步种子一致。
角色头由网关自身写入（先清理伪造值），控制器读取时可信。

## 4. 新增或修改的文件

    backend/services/barezen-identity-service/
    ├── src/main/java/.../auth/JwtService.java
    ├── src/main/java/.../auth/JwtClaims.java
    ├── src/main/java/.../user/UserService.java
    └── src/test/java/.../auth/JwtServiceTest.java

    backend/gateway/barezen-gateway/
    ├── src/main/java/.../security/GatewayJwtVerifier.java
    ├── src/main/java/.../security/GatewayAuthFilter.java
    ├── src/main/java/.../platform/SystemController.java
    └── src/test/java/.../platform/SystemControllerTest.java

## 5. 测试

新增或调整：

1. JWT 测试改用三参 `issue`，断言 `perms` 声明写入并被解析。
2. 网关 44 个测试：
   - 非 dev + PLATFORM_ADMIN + `PLATFORM.SYSTEM.READ` 允许。
   - 非 dev + PLATFORM_ADMIN 无权限 403。
   - 非 dev + 无关权限 403。
   - 伪造权限头但无角色 403（权限头只由网关写入）。
3. 全量 411 个测试通过。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw verify

## 7. 预期输出

    total=411
    gateway tests=44

## 8. 手工验证

1. dev 启动网关与身份服务，登录演示账号，解码访问令牌，
   `perms` 数组包含 20 个权限编码。
2. 携带令牌访问 `/platform-api/v1/system/services`，返回 200。
3. 用只绑定部分角色的账号登录（无 PLATFORM_ADMIN 角色），
   同一接口返回 403。
4. 手工构造带 `X-BareZen-Permissions: PLATFORM.SYSTEM.READ` 但无令牌的请求，
   返回 401；带伪造权限头与无效令牌同样 401。

## 9. 设计取舍

1. 权限放进 JWT 而不是网关实时查询。网关转发时零额外往返；
   代价是权限变更要等令牌过期后重新登录生效，访问令牌 TTL 较短（分钟级），
   可接受。实时查询版本留作后续优化。
2. `perms` 缺省兼容旧令牌。旧令牌没有该声明时解析为空集合，
   非 dev 环境自然被 403，不会放大权限。
3. 强制校验先落在平台状态接口。业务管理接口的权限点校验需要
   每个服务声明所需权限，属于后续逐服务接入的工作。
4. 布尔权限而不是角色继承。当前角色数量少，直接汇总去重即可；
   角色继承留到角色数量增长后引入。

## 10. 对应提交

    0bd213c feat: JWT 携带权限点并网关传递

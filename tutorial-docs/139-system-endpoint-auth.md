# 第 139 步：系统端点用 WebFilter 统一鉴权

上线审计 P0-3：`/platform-api/v1/system/services|queues` 是网关进程内控制器，
`DispatcherHandler` 先于路由匹配，`GlobalFilter` 不执行；客户端伪造
`X-BareZen-Roles` 即可读取服务拓扑，生产管理员反而 403。

## 1. 修复

新增 `SystemEndpointAccessFilter`（WebFilter，`HIGHEST_PRECEDENCE + 100`）：

1. 只作用于 `/platform-api/v1/system/**`，`/environment` 保持公开；
2. 纯 dev 配置直接放行，与既有本地行为一致；
3. 非 dev：必须 `Authorization: Bearer`，验签失败 401；认证关闭同样 401；
4. 角色必须包含 `PLATFORM_ADMIN` 且权限包含 `PLATFORM.SYSTEM.READ`，
   否则 403；
5. 通过后把验签得到的角色/权限写入请求头再交给控制器，
   客户端伪造的同名头被覆盖。

## 2. 验证

新增 6 个用例：dev 放行、environment 公开、prod 无令牌 401、伪造头+坏令牌 401、
普通 ADMIN 403、平台管理员注入头并放行。gateway 模块测试全绿。

## 3. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/platform/SystemEndpointAccessFilter.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/platform/SystemEndpointAccessFilterTest.java

## 4. 对应提交

- fix: 系统端点改用 WebFilter 统一鉴权
- docs: 补充系统端点鉴权教程

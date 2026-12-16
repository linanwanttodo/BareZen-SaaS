# 第 137 步：CORS 允许 PATCH；verify 不再回传签名密钥

两项上线审计问题一起修复：

1. P1 安全与通知：网关 CORS 未允许 PATCH，管理台「修改成员角色」被预检拦截；
2. P0-5：应用校验接口返回 `apiSecret`，且该接口经 admin 路由对外暴露，
   知道 API Key 的调用者可以取回签名密钥。

## 1. 修复

1. `GatewaySecurityConfiguration` 允许方法增加 `PATCH`，CORS 测试同步。
2. `TenantService.verifyApiKey` 返回视图时不再携带 `apiSecret`
   （签名密钥只在创建/轮换时返回一次）。
3. 相关测试改为断言 verify 响应中 `apiSecret` 为 null，
   并补充待验证账号预注册用例的前置断言不受影响。

## 2. 验证

- gateway 测试全绿（CORS 允许 PATCH）。
- tenant 全类测试通过：verify 返回 200、tenantId 正确、apiSecret 为 null；
  旧 Key 401、停用 401、审计动作完整。

## 3. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/config/GatewaySecurityConfiguration.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/cors/CorsConfigurationTest.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantService.java
    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/TenantApiTest.java

## 4. 对应提交

- fix: CORS 允许 PATCH 且 verify 不再返回签名密钥
- docs: 补充 CORS 与 verify 安全修复教程

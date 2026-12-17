# 第 143 步：权益授予要求查询参数与请求体租户一致

上线审计 P0-4 绕过路径之四：`grant` 只从 JSON 体取 `tenantId`，
参数级拦截器读不到请求体，完全跳过租户校验。

## 1. 修复

`POST /entitlements/grant?tenantId=` 改为：

1. `tenantId` 查询参数必填；
2. 请求体租户必须存在且与查询参数一致，否则 400；
3. 拦截器据此对查询参数做成员校验，跨租户授予被 404。

管理台客户端本来就带 `?tenantId=`，调用方式不变。

## 2. 验证

entitlement 全模块测试通过；新增用例：查询参数与请求体租户不一致返回 400。

## 3. 文件

    backend/services/barezen-entitlement-service/src/main/java/com/barezen/saas/entitlement/web/InternalEntitlementController.java
    backend/services/barezen-entitlement-service/src/test/java/com/barezen/saas/entitlement/EntitlementApiTest.java

## 4. 对应提交

- fix: 权益授予要求查询参数与请求体租户一致
- docs: 补充权益授予租户校验教程

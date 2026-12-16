# 第 140 步：租户路径变量参与校验

上线审计 P0-4 的绕过路径之二：拦截器只识别 `/internal-api/v1/tenants/` 前缀，
账单/支付/订阅等服务的 `/tenants/{tenantId}/...` 路径完全不受校验。

## 1. 修复

`TenantAuthorizationInterceptor`：

1. 路径解析改为识别任意 `.../tenants/{id}` 段，覆盖
   `/internal-api/v1/{domain}/tenants/{id}/...`；
2. 查询参数与路径变量同时出现且不一致时返回
   `COMMON_INVALID_ARGUMENT`，不再悄悄采用其中一个；
3. 非成员仍按 404 处理，管理员仍然放行。

## 2. 验证

common-web 测试全绿。新增用例：

1. 嵌套服务路径访问其他租户 → 404；
2. 嵌套路径访问自己租户 → 放行；
3. 查询参数与路径租户不一致 → 400。

## 3. 已知剩余

按资源 ID 的接口（`findById`）与只在 JSON 体传 tenantId 的写接口仍需在服务层
按资源归属校验，属下一步工作。

## 4. 文件

    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantAuthorizationInterceptor.java
    backend/platform/barezen-common-web/src/test/java/com/barezen/saas/common/web/security/TenantAuthorizationInterceptorTest.java

## 5. 对应提交

- fix: 租户路径变量参与授权校验
- docs: 补充租户路径校验教程

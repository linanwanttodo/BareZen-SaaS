# 第 182 步：租户成员管理校验调用者角色

审计 A-050：成员角色 OWNER / ADMIN / MEMBER 从未参与授权。
`changeMemberRole` 与 `removeMember` 只看目标成员和 OWNER 数量，不读取调用者身份；
普通 MEMBER 只要其全局身份角色带 `TENANT.WRITE`，就能降级或移除 OWNER、
把自己提升为 OWNER，完成租户接管。同时全局角色 `ADMIN` 被拦截器当作跨租户
管理员，容易与租户成员角色 `ADMIN` 混淆。

## 1. 修复

1. 新增 `TenantCaller(UUID userId, boolean platformAdmin)`。控制器从网关注入的
   `X-BareZen-User-Id` 与 `X-BareZen-Roles` 构造调用者；缺少用户身份返回 401。
   `platformAdmin` 仅对应全局角色 `ADMIN` / `PLATFORM_ADMIN`。
2. `TenantService` 的添加成员、调整角色、移除成员统一调用
   `requireMemberManager`：平台管理员放行；其他调用者必须是本租户 ACTIVE 成员，
   且成员角色为 OWNER 或 ADMIN，否则返回 403 `COMMON_FORBIDDEN`。
3. 角色边界：
   - 只有平台管理员或租户 OWNER 可以添加 OWNER、授予 OWNER、降级或移除现有 OWNER；
   - 租户 ADMIN 可以管理 MEMBER 与其他 ADMIN，但不能触碰 OWNER；
   - 保留“租户必须至少有一名 OWNER”的既有约束。
4. 在 `TenantAuthorizationInterceptor` 注释中明确：全局 `ADMIN` 是平台级角色，
   租户成员角色 `ADMIN` 只用于租户内部管理，不赋予跨租户访问权。

## 2. 测试

1. `TenantApiTest` 既有成员用例补充平台管理员调用头，角色调整与移除用例改由
   租户 OWNER 调用。
2. 新增 `memberRoleIsRequiredForMemberManagement`：
   - 租户 MEMBER 降级、移除 OWNER 以及把自己提升为 OWNER 均返回 403；
   - 租户 ADMIN 降级或移除 OWNER 返回 403，但可以把 MEMBER 提升为 ADMIN（200）。
3. 新增 `memberManagementRequiresCallerIdentity`：缺少 `X-BareZen-User-Id` 时
   添加、调角色、移除成员均返回 401。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-tenant-service test

tenant 36 个测试全部通过。

## 4. 文件

    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantCaller.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/tenant/TenantService.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/member/TenantMemberRepository.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/web/InternalTenantController.java
    backend/services/barezen-tenant-service/src/test/java/com/barezen/saas/tenant/TenantApiTest.java
    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/TenantAuthorizationInterceptor.java

## 5. 对应提交

- fix: 租户成员管理校验调用者角色

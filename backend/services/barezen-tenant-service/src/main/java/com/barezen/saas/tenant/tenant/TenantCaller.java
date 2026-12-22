package com.barezen.saas.tenant.tenant;

import java.util.UUID;

/**
 * 租户成员管理操作的调用者。
 *
 * <p>platformAdmin 来自网关注入的全局角色 ADMIN / PLATFORM_ADMIN，
 * 仅表示平台管理员；租户内权限仍按成员角色 OWNER / ADMIN 判断。</p>
 */
public record TenantCaller(UUID userId, boolean platformAdmin) {
}

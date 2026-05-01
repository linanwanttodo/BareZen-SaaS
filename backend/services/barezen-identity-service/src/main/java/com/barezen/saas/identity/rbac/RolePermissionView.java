package com.barezen.saas.identity.rbac;

import java.util.List;

/**
 * 角色权限视图。
 */
public record RolePermissionView(String role, List<String> permissions) {
}

package com.barezen.saas.identity.rbac;

import java.util.UUID;

/**
 * 权限点视图。
 */
public record PermissionView(UUID id, String code, String name) {
}

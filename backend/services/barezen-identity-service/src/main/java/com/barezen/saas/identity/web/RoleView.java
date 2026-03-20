package com.barezen.saas.identity.web;

import java.util.UUID;

/**
 * 角色视图。
 */
public record RoleView(UUID id, String code, String name) {
}

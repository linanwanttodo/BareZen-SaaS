package com.barezen.saas.tenant.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 内部调整租户成员角色请求。
 */
public record ChangeMemberRoleRequest(
        @NotBlank(message = "角色不能为空")
        @Pattern(regexp = "^(OWNER|ADMIN|MEMBER)$", message = "角色只能为 OWNER、ADMIN 或 MEMBER")
        String role) {
}

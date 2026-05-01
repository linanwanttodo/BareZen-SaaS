package com.barezen.saas.identity.rbac;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建权限点请求。
 */
public record CreatePermissionRequest(
        @NotBlank(message = "权限编码不能为空")
        String code,

        @NotBlank(message = "权限名称不能为空")
        String name) {
}

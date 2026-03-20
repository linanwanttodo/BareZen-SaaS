package com.barezen.saas.identity.web;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 内部角色分配请求。
 */
public record AssignRolesRequest(
        @NotEmpty(message = "角色列表不能为空")
        List<String> roles) {
}
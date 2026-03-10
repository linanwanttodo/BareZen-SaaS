package com.barezen.saas.tenant.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/**
 * 内部添加租户成员请求。
 */
public record AddMemberRequest(
        @NotNull(message = "用户 ID 不能为空")
        UUID userId,

        @NotBlank(message = "角色不能为空")
        @Pattern(regexp = "^(OWNER|ADMIN|MEMBER)$", message = "角色只能为 OWNER、ADMIN 或 MEMBER")
        String role) {
}
package com.barezen.saas.subscription.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * 内部创建客户请求。
 */
public record CreateCustomerRequest(
        @NotNull(message = "租户 ID 不能为空")
        UUID tenantId,

        @NotBlank(message = "邮箱不能为空")
        @Size(max = 320, message = "邮箱长度不能超过320个字符")
        String email,

        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过100个字符")
        String name,

        @Size(max = 100, message = "外部引用长度不能超过100个字符")
        String externalRef) {
}

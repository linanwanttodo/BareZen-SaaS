package com.barezen.saas.tenant.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 内部创建租户请求。
 */
public record CreateTenantRequest(
        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过100个字符")
        String name,

        @NotBlank(message = "slug 不能为空")
        @Pattern(
                regexp = "^[a-z0-9](?:[a-z0-9-]{1,38}[a-z0-9])$",
                message = "slug 需为3到40位小写字母、数字或连字符，且首尾不能为连字符")
        String slug) {
}
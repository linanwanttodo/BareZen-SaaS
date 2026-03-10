package com.barezen.saas.tenant.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 内部创建开发者应用请求。
 */
public record CreateApplicationRequest(
        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过100个字符")
        String name) {
}
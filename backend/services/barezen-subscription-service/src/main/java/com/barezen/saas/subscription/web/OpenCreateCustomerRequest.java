package com.barezen.saas.subscription.web;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 开放 API 创建客户请求。
 *
 * <p>租户来自 API Key 上下文，请求体不包含也不接受租户标识。</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenCreateCustomerRequest(
        @NotBlank(message = "邮箱不能为空")
        @Size(max = 320, message = "邮箱长度不能超过320个字符")
        String email,

        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过100个字符")
        String name,

        @Size(max = 100, message = "外部引用长度不能超过100个字符")
        String externalRef) {
}
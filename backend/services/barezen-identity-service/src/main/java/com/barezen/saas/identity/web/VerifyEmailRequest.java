package com.barezen.saas.identity.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 邮箱验证请求。
 */
public record VerifyEmailRequest(
        @NotBlank(message = "验证令牌不能为空")
        @Size(max = 128, message = "验证令牌长度不能超过128个字符")
        String token) {
}
package com.barezen.saas.identity.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 登录或内部认证请求。
 */
public record CredentialsRequest(
        @NotBlank(message = "邮箱不能为空")
        @Size(max = 320, message = "邮箱长度不能超过320个字符")
        String email,

        @NotBlank(message = "密码不能为空")
        @Size(max = 72, message = "密码长度不能超过72位")
        String password) {
}
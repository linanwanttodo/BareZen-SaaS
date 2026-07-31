package com.barezen.saas.identity.auth;

/**
 * 待发送的邮箱验证邮件。
 */
public record VerificationMail(String email, String displayName, String token) {
}
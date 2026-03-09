package com.barezen.saas.identity.auth;

/**
 * 已签发的访问令牌。
 *
 * @param accessToken      紧凑格式 JWT
 * @param expiresInSeconds 有效秒数
 */
public record IssuedToken(String accessToken, long expiresInSeconds) {
}
package com.barezen.saas.identity.auth;

import java.time.Instant;
import java.util.List;

/**
 * 校验通过的 JWT 声明。
 *
 * @param subject     用户 ID
 * @param issuer      签发方
 * @param audience    受众
 * @param issuedAt    签发时间
 * @param expiresAt   过期时间
 * @param roles       角色编码
 * @param permissions 权限点编码，来自角色权限关联
 */
public record JwtClaims(
        String subject,
        String issuer,
        String audience,
        Instant issuedAt,
        Instant expiresAt,
        List<String> roles,
        List<String> permissions) {
}
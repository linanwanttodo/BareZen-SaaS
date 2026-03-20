package com.barezen.saas.identity.web;

import java.util.List;
import java.util.UUID;

/**
 * 登录或刷新成功后的令牌视图。
 */
public record TokenResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        long refreshExpiresIn,
        UUID userId,
        String displayName,
        List<String> roles) {

    public static final String BEARER = "Bearer";
}
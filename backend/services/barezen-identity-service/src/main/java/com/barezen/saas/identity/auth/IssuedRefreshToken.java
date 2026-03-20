package com.barezen.saas.identity.auth;

import java.time.Duration;

/**
 * 签发后的刷新令牌。
 *
 * <p>明文令牌只在这里返回一次，调用方不能从实体反推。</p>
 */
public record IssuedRefreshToken(String token, long expiresInSeconds) {

    /**
     * 用有效期换算响应中的秒数。
     */
    public static IssuedRefreshToken of(String token, Duration ttl) {
        return new IssuedRefreshToken(token, ttl.toSeconds());
    }
}
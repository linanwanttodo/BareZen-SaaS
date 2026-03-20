package com.barezen.saas.identity.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Identity 令牌配置。
 *
 * <p>签名密钥不提供生产默认值；dev 的默认密钥只写在 application-dev.yml。</p>
 */
@ConfigurationProperties(prefix = "barezen.identity")
public class JwtProperties {

    /**
     * HMAC-SHA256 签名密钥，至少 32 字节。
     */
    private String jwtSecret;

    /**
     * 令牌签发方。
     */
    private String issuer = "barezen-identity";

    /**
     * 令牌受众。
     */
    private String audience = "barezen-api";

    /**
     * 访问令牌有效期。
     */
    private Duration accessTokenTtl = Duration.ofMinutes(15);

    /**
     * 刷新令牌有效期。
     */
    private Duration refreshTokenTtl = Duration.ofDays(30);

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    public void setAccessTokenTtl(Duration accessTokenTtl) {
        this.accessTokenTtl = accessTokenTtl;
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    public void setRefreshTokenTtl(Duration refreshTokenTtl) {
        this.refreshTokenTtl = refreshTokenTtl;
    }
}
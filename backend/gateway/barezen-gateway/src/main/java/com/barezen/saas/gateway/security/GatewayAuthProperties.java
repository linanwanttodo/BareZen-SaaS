package com.barezen.saas.gateway.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 网关令牌校验配置。
 *
 * <p>签名密钥与身份服务共享，只在部署环境注入；仓库内不提供生产默认值。</p>
 */
@ConfigurationProperties(prefix = "barezen.gateway.auth")
public class GatewayAuthProperties {

    /** HMAC-SHA256 签名密钥，至少 32 字节。 */
    private String jwtSecret;

    /** 允许的签发方。 */
    private String issuer = "barezen-identity";

    /** 允许的受众。 */
    private String audience = "barezen-api";

    /** 允许的时钟偏移。 */
    private Duration clockSkew = Duration.ofSeconds(30);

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

    public Duration getClockSkew() {
        return clockSkew;
    }

    public void setClockSkew(Duration clockSkew) {
        this.clockSkew = clockSkew;
    }
}
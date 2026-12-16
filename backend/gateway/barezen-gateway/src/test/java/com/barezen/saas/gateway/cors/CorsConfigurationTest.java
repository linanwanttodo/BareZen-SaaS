package com.barezen.saas.gateway.cors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import com.barezen.saas.gateway.config.GatewaySecurityConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;

/**
 * CORS 白名单测试。
 */
class CorsConfigurationTest {

    private BareZenSecurityProperties propertiesWith(String... origins) {
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setCorsAllowedOrigins(List.of(origins));
        return properties;
    }

    private CorsConfiguration configurationOf(String... origins) {
        BareZenSecurityProperties properties = propertiesWith(origins);
        // 复用生产配置类的逻辑
        return new GatewaySecurityConfiguration().corsConfiguration(properties);
    }

    @Test
    void allowedOriginsComeFromWhitelist() {
        CorsConfiguration config = configurationOf("http://127.0.0.1:5173", "http://127.0.0.1:5176");

        assertEquals(List.of("http://127.0.0.1:5173", "http://127.0.0.1:5176"), config.getAllowedOrigins());
        assertTrue(config.checkOrigin("http://127.0.0.1:5173") != null);
        assertTrue(config.checkOrigin("http://evil.example") == null);
    }

    @Test
    void wildcardOriginIsNotAllowed() {
        CorsConfiguration config = configurationOf("http://127.0.0.1:5173");

        // 通配来源被拒绝，凭证模式不允许 *
        assertTrue(config.checkOrigin("*") == null);
        assertFalse(List.of("*").equals(config.getAllowedOrigins()));
    }

    @Test
    void emptyWhitelistAllowsNothing() {
        CorsConfiguration config = configurationOf();

        assertTrue(config.checkOrigin("http://127.0.0.1:5173") == null);
    }

    @Test
    void methodsAndHeadersAreExplicit() {
        CorsConfiguration config = configurationOf("http://127.0.0.1:5173");

        assertEquals(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"), config.getAllowedMethods());
        assertTrue(config.getAllowedHeaders().contains("Authorization"));
        assertTrue(config.getAllowCredentials());
        assertEquals(3600L, config.getMaxAge());
    }

    @Test
    void openApiKeyAndPaginationHeadersAreAllowed() {
        CorsConfiguration config = configurationOf("http://127.0.0.1:5173");

        assertTrue(config.getAllowedHeaders().contains("X-Api-Key"));
        assertTrue(config.getExposedHeaders().containsAll(
                List.of("X-Total-Count", "X-Page", "X-Page-Size")));
    }
}

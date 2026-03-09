package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class GatewayStartupGuardTest {

    @Test
    void devProfileAllowsAuthenticationDisabled() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, "http://127.0.0.1:8080", "http://127.0.0.1:5176");

        assertDoesNotThrow(guard::check);
    }

    @Test
    void productionFailsWhenAuthenticationIsDisabled() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setCorsAllowedOrigins(java.util.List.of("https://console.example.com"));

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, "https://api.example.com", "https://docs.example.com");

        IllegalStateException error = assertThrows(IllegalStateException.class, guard::check);
        assertTrue(error.getMessage().contains("authentication-enabled"));
    }

    @Test
    void productionFailsWithLoopbackAddresses() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setAuthenticationEnabled(true);
        properties.setCorsAllowedOrigins(java.util.List.of("https://console.example.com"));

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, "http://127.0.0.1:8080", "https://docs.example.com");

        IllegalStateException error = assertThrows(IllegalStateException.class, guard::check);
        assertTrue(error.getMessage().contains("api-base"));
    }

    @Test
    void productionPassesWithCompleteConfiguration() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setAuthenticationEnabled(true);
        properties.setCorsAllowedOrigins(java.util.List.of("https://console.example.com"));

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, "https://api.example.com", "https://docs.example.com");

        assertDoesNotThrow(guard::check);
    }
}
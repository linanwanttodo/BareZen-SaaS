package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertFalse;

class GatewayStartupGuardTest {

    private static final String TEST_SECRET = "0123456789abcdef0123456789abcdef";

    private static GatewayJwtVerifier verifier(String secret) {
        GatewayAuthProperties authProperties = new GatewayAuthProperties();
        authProperties.setJwtSecret(secret);
        return new GatewayJwtVerifier(authProperties);
    }

    @Test
    void devProfileAllowsAuthenticationDisabled() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(""), "http://127.0.0.1:8080",
                "http://127.0.0.1:5176");

        assertDoesNotThrow(guard::check);
    }

    @Test
    void productionFailsWhenAuthenticationIsDisabled() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setCorsAllowedOrigins(java.util.List.of("https://console.example.com"));

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(TEST_SECRET),
                "https://api.example.com", "https://docs.example.com");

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
                environment, properties, verifier(TEST_SECRET),
                "http://127.0.0.1:8080", "https://docs.example.com");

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
        properties.setInternalToken("internal-secret");

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(TEST_SECRET),
                "https://api.example.com", "https://docs.example.com");

        assertDoesNotThrow(guard::check);
    }

    @Test
    void productionFailsWhenInternalTokenIsMissing() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setAuthenticationEnabled(true);
        properties.setCorsAllowedOrigins(java.util.List.of("https://console.example.com"));

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(TEST_SECRET),
                "https://api.example.com", "https://docs.example.com");

        IllegalStateException error = assertThrows(IllegalStateException.class, guard::check);
        assertTrue(error.getMessage().contains("internal-token"));
    }

    @Test
    void productionFailsWhenJwtSecretIsMissing() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setAuthenticationEnabled(true);
        properties.setCorsAllowedOrigins(java.util.List.of("https://console.example.com"));

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(""),
                "https://api.example.com", "https://docs.example.com");

        IllegalStateException error = assertThrows(IllegalStateException.class, guard::check);
        assertTrue(error.getMessage().contains("jwt-secret"));
    }

    @Test
    void wildcardCorsIsRejectedInProduction() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setAuthenticationEnabled(true);
        properties.setCorsAllowedOrigins(java.util.List.of("*"));

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(TEST_SECRET),
                "https://api.example.com", "https://docs.example.com");

        IllegalStateException error = assertThrows(IllegalStateException.class, guard::check);
        assertTrue(error.getMessage().contains("通配符"));
    }

    @Test
    void noProfileWithAuthenticationEnabledStillChecks() {
        MockEnvironment environment = new MockEnvironment();
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setAuthenticationEnabled(true);
        properties.setCorsAllowedOrigins(java.util.List.of("https://console.example.com"));

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(TEST_SECRET),
                "https://api.example.com", "https://docs.example.com");

        IllegalStateException error = assertThrows(IllegalStateException.class, guard::check);
        assertTrue(error.getMessage().contains("internal-token"));
    }

    @Test
    void noProfileWithLoopbackAndAuthenticationDisabledSkipsChecks() {
        MockEnvironment environment = new MockEnvironment();
        BareZenSecurityProperties properties = new BareZenSecurityProperties();

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(""),
                "http://127.0.0.1:8080", "http://127.0.0.1:5176");

        assertDoesNotThrow(guard::check);
    }

    @Test
    void noProfileWithExternalApiBaseAndAuthenticationDisabledFails() {
        MockEnvironment environment = new MockEnvironment();
        BareZenSecurityProperties properties = new BareZenSecurityProperties();

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(""),
                "https://api.example.com", "https://docs.example.com");

        IllegalStateException error = assertThrows(IllegalStateException.class, guard::check);
        assertTrue(error.getMessage().contains("authentication-enabled"));
    }

    @Test
    void noProfileWithLoopbackApiBaseSkipsChecks() {
        MockEnvironment environment = new MockEnvironment();
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setAuthenticationEnabled(true);

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(""),
                "http://127.0.0.1:8080", "http://127.0.0.1:5176");

        assertDoesNotThrow(guard::check);
    }

    @Test
    void prodAndDevTogetherAreNotTreatedAsDevelopment() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod", "dev");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();

        GatewayStartupGuard guard = new GatewayStartupGuard(
                environment, properties, verifier(TEST_SECRET),
                "https://api.example.com", "https://docs.example.com");

        IllegalStateException error = assertThrows(IllegalStateException.class, guard::check);
        assertFalse(error.getMessage().isBlank());
    }
}

package com.barezen.saas.common.security.guard;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class SecurityStartupGuardTest {

    private BareZenSecurityProperties fullProperties() {
        BareZenSecurityProperties properties = new BareZenSecurityProperties();
        properties.setAuthenticationEnabled(true);
        properties.setCorsAllowedOrigins(List.of("https://app.example"));
        properties.setInternalToken("internal-secret");
        return properties;
    }

    @Test
    void devAllowsDisabledAuthentication() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        BareZenSecurityProperties properties = new BareZenSecurityProperties();

        assertDoesNotThrow(() -> new SecurityStartupGuard(properties, environment).check());
    }

    @Test
    void prodWithoutSecurityConfigFails() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new SecurityStartupGuard(new BareZenSecurityProperties(), environment).check());
        assertTrue(exception.getMessage().contains("authentication-enabled"));
        assertTrue(exception.getMessage().contains("cors.allowed-origins"));
    }

    @Test
    void prodWithFullSecurityConfigPasses() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db/service")
                .withProperty("spring.datasource.password", "configured-password")
                .withProperty("spring.rabbitmq.host", "rabbit")
                .withProperty("spring.rabbitmq.password", "configured-password");
        environment.setActiveProfiles("prod");

        assertDoesNotThrow(() -> new SecurityStartupGuard(fullProperties(), environment).check());
    }

    @Test
    void prodWithoutDatabasePasswordFails() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db/service");
        environment.setActiveProfiles("prod");

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new SecurityStartupGuard(fullProperties(), environment).check());
        assertTrue(exception.getMessage().contains("spring.datasource.password"));
    }

    @Test
    void prodWithoutRabbitPasswordFails() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db/service")
                .withProperty("spring.datasource.password", "configured-password")
                .withProperty("spring.rabbitmq.host", "rabbit");
        environment.setActiveProfiles("prod");

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new SecurityStartupGuard(fullProperties(), environment).check());
        assertTrue(exception.getMessage().contains("spring.rabbitmq.password"));
    }

    @Test
    void wildcardCorsFails() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = fullProperties();
        properties.setCorsAllowedOrigins(List.of("*"));

        assertThrows(IllegalStateException.class,
                () -> new SecurityStartupGuard(properties, environment).check());
    }

    @Test
    void prodWithoutInternalTokenFails() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = fullProperties();
        properties.setInternalToken("  ");

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new SecurityStartupGuard(properties, environment).check());
        assertTrue(exception.getMessage().contains("internal-token"));
    }

    @Test
    void prodWithoutCorsFails() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BareZenSecurityProperties properties = fullProperties();
        properties.setCorsAllowedOrigins(List.of());

        assertThrows(IllegalStateException.class,
                () -> new SecurityStartupGuard(properties, environment).check());
    }
}

package com.barezen.saas.identity.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.identity.config.JwtProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * JWT 签发与校验的纯单元测试。
 */
class JwtServiceTest {

    private static final String SECRET = "test-signing-key-0123456789-abcdefghijklmnopqrstuvwxyz";
    private static final String OTHER_SECRET = "second-signing-key-0123456789-zyxwvutsrqponmlkjihgfedcba";
    private static final Instant FIXED_NOW = Instant.parse("2026-01-01T08:00:00Z");

    @Test
    void issuesTokenThatCanBeParsed() {
        Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        JwtService jwtService = newService(SECRET, clock);
        UUID userId = UUID.randomUUID();

        IssuedToken issued = jwtService.issue(userId, List.of("ADMIN", "USER"), List.of("TENANT.READ"));

        assertNotNull(issued.accessToken());
        assertEquals(900, issued.expiresInSeconds());

        JwtClaims claims = jwtService.parse(issued.accessToken());
        assertEquals(userId.toString(), claims.subject());
        assertEquals("barezen-identity", claims.issuer());
        assertEquals("barezen-api", claims.audience());
        assertEquals(FIXED_NOW, claims.issuedAt());
        assertEquals(FIXED_NOW.plus(Duration.ofMinutes(15)), claims.expiresAt());
        assertEquals(List.of("ADMIN", "USER"), claims.roles());
    }

    @Test
    void rejectsExpiredToken() {
        Clock issuedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        IssuedToken issued = newService(SECRET, issuedClock).issue(UUID.randomUUID(), List.of("ADMIN"), List.of());

        Clock laterClock = Clock.offset(issuedClock, Duration.ofMinutes(16));
        JwtService parser = newService(SECRET, laterClock);

        BareZenException exception = assertThrows(BareZenException.class,
                () -> parser.parse(issued.accessToken()));
        assertEquals(CommonErrorCode.UNAUTHORIZED, exception.errorCode());
    }

    @Test
    void rejectsTokenSignedWithAnotherSecret() {
        Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        IssuedToken issued = newService(SECRET, clock).issue(UUID.randomUUID(), List.of("ADMIN"), List.of());
        JwtService parser = newService(OTHER_SECRET, clock);

        BareZenException exception = assertThrows(BareZenException.class,
                () -> parser.parse(issued.accessToken()));
        assertEquals(CommonErrorCode.UNAUTHORIZED, exception.errorCode());
    }

    @Test
    void rejectsTamperedPayload() {
        Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        JwtService jwtService = newService(SECRET, clock);
        IssuedToken issued = jwtService.issue(UUID.randomUUID(), List.of("ADMIN"), List.of());
        String[] parts = issued.accessToken().split("\\.");
        char firstPayloadChar = parts[1].charAt(0);
        char flippedChar = firstPayloadChar == 'A' ? 'B' : 'A';
        String tampered = parts[0] + "." + flippedChar + parts[1].substring(1) + "." + parts[2];

        BareZenException exception = assertThrows(BareZenException.class,
                () -> jwtService.parse(tampered));
        assertEquals(CommonErrorCode.UNAUTHORIZED, exception.errorCode());
    }

    @Test
    void requiresAtLeast32BytesOfSecret() {
        JwtProperties properties = properties("too-short");

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new JwtService(properties, JsonMapper.builder().build(), Clock.systemUTC()));
        assertTrue(exception.getMessage().contains("32"));
    }

    private static JwtService newService(String secret, Clock clock) {
        return new JwtService(properties(secret), JsonMapper.builder().build(), clock);
    }

    private static JwtProperties properties(String secret) {
        JwtProperties properties = new JwtProperties();
        properties.setJwtSecret(secret);
        properties.setIssuer("barezen-identity");
        properties.setAudience("barezen-api");
        properties.setAccessTokenTtl(Duration.ofMinutes(15));
        return properties;
    }
}
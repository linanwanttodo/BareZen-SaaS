package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

class GatewayAuthFilterTest {

    private static final String SECRET = "test-secret-key-with-at-least-32-bytes!!";
    private static final String ALGORITHM = "Hmac" + "SHA256";

    private static GatewayAuthFilter filter(boolean authenticationEnabled) {
        GatewayAuthProperties properties = new GatewayAuthProperties();
        properties.setJwtSecret(SECRET);
        BareZenSecurityProperties security = new BareZenSecurityProperties();
        security.setAuthenticationEnabled(authenticationEnabled);
        return new GatewayAuthFilter(security, new GatewayJwtVerifier(properties),
                apiKey -> reactor.core.publisher.Mono.just(java.util.Optional.empty()),
                new ApiKeyRateLimiter(120));
    }

    @Test
    void authenticationDisabledLetsRequestsThrough() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/products").build());

        filter(false).filter(exchange, chain).block();

        assertTrue(called.get());
    }

    @Test
    void protectedPathWithoutTokenReturnsUnauthorized() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/products").build());

        filter(true).filter(exchange, chain).block();

        assertFalse(called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void publicLoginPathDoesNotRequireToken() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/platform-api/v1/auth/login").build());

        filter(true).filter(exchange, chain).block();

        assertTrue(called.get());
    }

    @Test
    void systemServicesRequiresTokenWhenAuthenticationEnabled() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/platform-api/v1/system/services").build());

        filter(true).filter(exchange, chain).block();

        assertFalse(called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void publicCheckoutPathDoesNotRequireToken() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get(
                        "/platform-api/v1/checkout/sessions/6f1c4a1e-0000-4000-8000-000000000001")
                        .build());

        filter(true).filter(exchange, chain).block();

        assertTrue(called.get());
    }

    @Test
    void validTokenPassesCallerHeadersAndStripsClientValues() {
        AtomicBoolean called = new AtomicBoolean();
        AtomicReference<String> userId = new AtomicReference<>();
        AtomicReference<String> roles = new AtomicReference<>();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            userId.set(exchange.getRequest().getHeaders().getFirst(GatewayAuthFilter.USER_HEADER));
            roles.set(exchange.getRequest().getHeaders().getFirst(GatewayAuthFilter.ROLES_HEADER));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/products")
                        .header("Authorization", "Bearer " + token("user-1", "ADMIN"))
                        .header(GatewayAuthFilter.USER_HEADER, "forged")
                        .build());

        filter(true).filter(exchange, chain).block();

        assertTrue(called.get());
        assertEquals("user-1", userId.get());
        assertEquals("ADMIN", roles.get());
    }

    @Test
    void openApiRequiresValidKey() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        BareZenSecurityProperties security = new BareZenSecurityProperties();
        security.setAuthenticationEnabled(true);
        GatewayAuthFilter filter = new GatewayAuthFilter(security,
                new GatewayJwtVerifier(new GatewayAuthProperties()),
                key -> reactor.core.publisher.Mono.just("bz_live_ok".equals(key)
                        ? java.util.Optional.of(new ApiKeyVerifier.Identity(
                                java.util.UUID.randomUUID(), java.util.UUID.randomUUID()))
                        : java.util.Optional.empty()),
                new ApiKeyRateLimiter(120));
        ServerWebExchange denied = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me").build());
        filter.filter(denied, chain).block();
        assertFalse(called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, denied.getResponse().getStatusCode());

        AtomicReference<String> tenant = new AtomicReference<>();
        GatewayFilterChain capture = exchange -> {
            called.set(true);
            tenant.set(exchange.getRequest().getHeaders().getFirst("X-BareZen-Tenant-Id"));
            return Mono.empty();
        };
        ServerWebExchange allowed = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "bz_live_ok").build());
        filter.filter(allowed, capture).block();
        assertTrue(called.get());
        assertTrue(tenant.get() != null && !tenant.get().isBlank());
    }

    @Test
    void invalidTokenIsRejected() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/customers")
                        .header("Authorization", "Bearer not-a-token")
                        .build());

        filter(true).filter(exchange, chain).block();

        assertFalse(called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    private static String token(String subject, String... roles) {
        try {
            String header = base64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
            String claims = base64("{\"sub\":\"" + subject + "\",\"iss\":\"barezen-identity\","
                    + "\"aud\":\"barezen-api\",\"exp\":" + (System.currentTimeMillis() / 1000 + 600)
                    + ",\"roles\":[\"" + String.join("\",\"", roles) + "\"]}");
            String signingInput = header + "." + claims;
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            String signature = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII)));
            return signingInput + "." + signature;
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String base64(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}

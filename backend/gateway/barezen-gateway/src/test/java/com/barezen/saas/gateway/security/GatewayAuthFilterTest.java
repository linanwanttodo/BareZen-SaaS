package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import com.barezen.saas.common.web.security.PermissionInterceptor;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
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
    private static final String API_KEY_TENANT = "11111111-1111-4111-8111-111111111111";
    private static final String API_KEY_APPLICATION = "22222222-2222-4222-8222-222222222222";
    private static final String FORGED_TENANT = "99999999-9999-4999-8999-999999999999";

    private static GatewayAuthFilter apiKeyFilter(int rateLimit) {
        return apiKeyFilter(rateLimit, null);
    }

    private static GatewayAuthFilter apiKeyFilter(int rateLimit, String apiSecret) {
        BareZenSecurityProperties security = new BareZenSecurityProperties();
        security.setAuthenticationEnabled(true);
        return new GatewayAuthFilter(security,
                new GatewayJwtVerifier(new GatewayAuthProperties()),
                key -> Mono.just("bz_live_ok".equals(key)
                        ? java.util.Optional.of(new ApiKeyVerifier.Identity(
                                java.util.UUID.fromString(API_KEY_TENANT),
                                java.util.UUID.fromString(API_KEY_APPLICATION),
                                apiSecret))
                        : java.util.Optional.empty()),
                new ApiKeyRateLimiter(rateLimit, 10_000),
                new GatewayClientAddressProperties());
    }

    private static GatewayAuthFilter filter(boolean authenticationEnabled) {
        GatewayAuthProperties properties = new GatewayAuthProperties();
        properties.setJwtSecret(SECRET);
        BareZenSecurityProperties security = new BareZenSecurityProperties();
        security.setAuthenticationEnabled(authenticationEnabled);
        return new GatewayAuthFilter(security, new GatewayJwtVerifier(properties),
                apiKey -> reactor.core.publisher.Mono.just(java.util.Optional.empty()),
                new ApiKeyRateLimiter(120, 10_000),
                new GatewayClientAddressProperties());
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
    void forgedForwardedForIsReplacedWithPeerAddress() {
        AtomicReference<String> forwarded = new AtomicReference<>();
        GatewayFilterChain capture = exchange -> {
            forwarded.set(exchange.getRequest().getHeaders().getFirst("X-Forwarded-For"));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/products")
                        .remoteAddress(new java.net.InetSocketAddress("203.0.113.7", 12345))
                        .header("X-Forwarded-For", "10.9.9.9")
                        .header("X-Real-IP", "10.9.9.9")
                        .build());

        filter(false).filter(exchange, capture).block();

        assertEquals("203.0.113.7", forwarded.get());
    }

    private static GatewayAuthFilter filterWithTrustedProxy(String proxy) {
        GatewayAuthProperties properties = new GatewayAuthProperties();
        properties.setJwtSecret(SECRET);
        BareZenSecurityProperties security = new BareZenSecurityProperties();
        security.setAuthenticationEnabled(false);
        GatewayClientAddressProperties clientAddress = new GatewayClientAddressProperties();
        clientAddress.setTrustedProxies(java.util.List.of(proxy));
        return new GatewayAuthFilter(security, new GatewayJwtVerifier(properties),
                apiKey -> reactor.core.publisher.Mono.just(java.util.Optional.empty()),
                new ApiKeyRateLimiter(120, 10_000), clientAddress);
    }

    @Test
    void trustedProxyClientAddressIsForwarded() {
        AtomicReference<String> forwarded = new AtomicReference<>();
        GatewayFilterChain capture = exchange -> {
            forwarded.set(exchange.getRequest().getHeaders().getFirst("X-Forwarded-For"));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/products")
                        .remoteAddress(new java.net.InetSocketAddress("203.0.113.7", 12345))
                        .header("X-Forwarded-For", "1.2.3.4, 198.51.100.4")
                        .build());

        filterWithTrustedProxy("203.0.113.7").filter(exchange, capture).block();

        assertEquals("198.51.100.4", forwarded.get());
    }

    @Test
    void trustedProxyWithInvalidForwardedValueFallsBackToPeer() {
        AtomicReference<String> forwarded = new AtomicReference<>();
        GatewayFilterChain capture = exchange -> {
            forwarded.set(exchange.getRequest().getHeaders().getFirst("X-Forwarded-For"));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/products")
                        .remoteAddress(new java.net.InetSocketAddress("203.0.113.7", 12345))
                        .header("X-Forwarded-For", "attacker.example")
                        .build());

        filterWithTrustedProxy("203.0.113.7").filter(exchange, capture).block();

        assertEquals("203.0.113.7", forwarded.get());
    }

    @Test
    void authenticationDisabledStillPropagatesValidCallerHeaders() {
        AtomicReference<String> userId = new AtomicReference<>();
        GatewayFilterChain capture = exchange -> {
            userId.set(exchange.getRequest().getHeaders().getFirst(GatewayAuthFilter.USER_HEADER));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/tenants/my")
                        .header("Authorization", "Bearer " + token("user-1", "ADMIN"))
                        .build());

        filter(false).filter(exchange, capture).block();

        assertEquals("user-1", userId.get());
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
    void rejectsParentDirectoryTraversalBeforeRouting() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/platform-api/v1/checkout/../open/subscriptions").build());

        filter(false).filter(exchange, chain).block();

        assertFalse(called.get());
        assertEquals(HttpStatus.BAD_REQUEST, exchange.getResponse().getStatusCode());
    }

    @Test
    void rejectsEncodedTraversalSegments() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.method(org.springframework.http.HttpMethod.GET,
                        java.net.URI.create(
                                "http://localhost/platform-api/v1/checkout/%2e%2e/open/subscriptions"))
                        .build());

        filter(false).filter(exchange, chain).block();

        assertEquals(HttpStatus.BAD_REQUEST, exchange.getResponse().getStatusCode(),
                "raw=" + exchange.getRequest().getURI().getRawPath());
        assertFalse(called.get());
    }

    @Test
    void stripsForgedTenantAndApplicationHeadersOnPublicRoute() {
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<String> application = new AtomicReference<>();
        GatewayFilterChain capture = exchange -> {
            tenant.set(exchange.getRequest().getHeaders()
                    .getFirst(GatewayAuthFilter.TENANT_HEADER));
            application.set(exchange.getRequest().getHeaders()
                    .getFirst(GatewayAuthFilter.APPLICATION_HEADER));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/platform-api/v1/auth/login")
                        .header(GatewayAuthFilter.TENANT_HEADER, FORGED_TENANT)
                        .header(GatewayAuthFilter.APPLICATION_HEADER, "forged-app")
                        .build());

        filter(false).filter(exchange, capture).block();

        assertNull(tenant.get());
        assertNull(application.get());
    }

    @Test
    void openApiRequiresValidKey() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        GatewayAuthFilter filter = apiKeyFilter(120);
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
    void openApiWithSecretRequiresValidSignature() throws Exception {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        GatewayAuthFilter filter = apiKeyFilter(120, "bz_sk_test");
        ServerWebExchange unsigned = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "bz_live_ok").build());
        filter.filter(unsigned, chain).block();
        assertFalse(called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, unsigned.getResponse().getStatusCode());

        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String nonce = "nonce-verify-12345";
        String signature = openApiSignature("GET", "/open-api/v1/me", timestamp,
                nonce, "", "bz_sk_test");
        ServerWebExchange signed = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "bz_live_ok")
                        .header(OpenApiSignatureVerifier.TIMESTAMP_HEADER, timestamp)
                        .header(OpenApiSignatureVerifier.NONCE_HEADER, nonce)
                        .header(OpenApiSignatureVerifier.SIGNATURE_HEADER, signature)
                        .build());
        filter.filter(signed, chain).block();
        assertTrue(called.get());
    }

    private static String openApiSignature(String method, String path, String timestamp,
                                           String nonce, String body, String secret)
            throws Exception {
        String bodyHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(body.getBytes(StandardCharsets.UTF_8)));
        String canonical = method + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n"
                + bodyHash;
        Mac mac = Mac.getInstance(ALGORITHM);
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
        return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void openApiReturns503WhenTenantServiceIsUnavailable() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        BareZenSecurityProperties security = new BareZenSecurityProperties();
        security.setAuthenticationEnabled(true);
        GatewayAuthFilter failing = new GatewayAuthFilter(security,
                new GatewayJwtVerifier(new GatewayAuthProperties()),
                key -> Mono.error(new TenantVerifierUnavailableException("租户服务暂时不可用",
                        new IllegalStateException("boom"))),
                new ApiKeyRateLimiter(120, 10_000),
                new GatewayClientAddressProperties());

        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "bz_live_ok").build());
        failing.filter(exchange, chain).block();

        assertFalse(called.get());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exchange.getResponse().getStatusCode());
    }

    @Test
    void openApiStripsForgedCallerHeaders() {
        AtomicReference<String> userId = new AtomicReference<>();
        AtomicReference<String> roles = new AtomicReference<>();
        AtomicReference<String> tenant = new AtomicReference<>();
        GatewayFilterChain capture = exchange -> {
            userId.set(exchange.getRequest().getHeaders().getFirst(GatewayAuthFilter.USER_HEADER));
            roles.set(exchange.getRequest().getHeaders().getFirst(GatewayAuthFilter.ROLES_HEADER));
            tenant.set(exchange.getRequest().getHeaders().getFirst("X-BareZen-Tenant-Id"));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "bz_live_ok")
                        .header(GatewayAuthFilter.USER_HEADER, "forged-user")
                        .header(GatewayAuthFilter.ROLES_HEADER, "PLATFORM_ADMIN")
                        .header("X-BareZen-Tenant-Id", FORGED_TENANT)
                        .build());

        apiKeyFilter(120).filter(exchange, capture).block();

        assertNull(userId.get());
        assertNull(roles.get());
        assertEquals(API_KEY_TENANT, tenant.get());
    }

    @Test
    void stripsClientSuppliedInternalToken() {
        AtomicReference<String> leaked = new AtomicReference<>();
        GatewayFilterChain capture = exchange -> {
            leaked.set(exchange.getRequest().getHeaders()
                    .getFirst(PermissionInterceptor.INTERNAL_TOKEN_HEADER));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/platform-api/v1/auth/login")
                        .header(PermissionInterceptor.INTERNAL_TOKEN_HEADER, "leaked-token")
                        .build());

        filter(false).filter(exchange, capture).block();

        assertNull(leaked.get());
    }

    @Test
    void openApiRateLimitAppliesBeforeKeyVerification() {
        GatewayAuthFilter filter = apiKeyFilter(1);
        GatewayFilterChain chain = exchange -> Mono.empty();

        ServerWebExchange first = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "invalid-key").build());
        filter.filter(first, chain).block();
        assertEquals(HttpStatus.UNAUTHORIZED, first.getResponse().getStatusCode());

        ServerWebExchange second = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "invalid-key").build());
        filter.filter(second, chain).block();
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, second.getResponse().getStatusCode());
    }

    @Test
    void openApiRateLimitReturnsTooManyRequests() {
        GatewayAuthFilter filter = apiKeyFilter(1);
        GatewayFilterChain chain = exchange -> Mono.empty();

        ServerWebExchange first = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "bz_live_ok").build());
        filter.filter(first, chain).block();
        ServerWebExchange second = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me")
                        .header("X-Api-Key", "bz_live_ok").build());
        filter.filter(second, chain).block();

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, second.getResponse().getStatusCode());
        assertEquals("60", second.getResponse().getHeaders().getFirst("Retry-After"));
    }

    @Test
    void expiredTokenIsRejected() {
        AtomicBoolean called = new AtomicBoolean();
        GatewayFilterChain chain = exchange -> {
            called.set(true);
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/products")
                        .header("Authorization", "Bearer " + tokenAt("user-1", -60, "PLATFORM_ADMIN"))
                        .build());

        filter(true).filter(exchange, chain).block();

        assertFalse(called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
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

    @Test
    void validTokenPassesPermissionsHeader() {
        AtomicReference<String> permissions = new AtomicReference<>();
        GatewayFilterChain chain = exchange -> {
            permissions.set(exchange.getRequest().getHeaders()
                    .getFirst(GatewayAuthFilter.PERMISSIONS_HEADER));
            return Mono.empty();
        };
        ServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin-api/v1/products")
                        .header("Authorization", "Bearer " + tokenWithPermissions(
                                "user-1", "ADMIN", "TENANT.READ", "TENANT.WRITE"))
                        .header(GatewayAuthFilter.PERMISSIONS_HEADER, "FORGED.PERM")
                        .build());

        filter(true).filter(exchange, chain).block();

        assertEquals("TENANT.READ,TENANT.WRITE", permissions.get());
    }

    private static String tokenWithPermissions(String subject, String role,
                                               String... permissions) {
        try {
            String header = base64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
            String claims = base64("{\"sub\":\"" + subject + "\",\"iss\":\"barezen-identity\","
                    + "\"aud\":\"barezen-api\",\"exp\":"
                    + (System.currentTimeMillis() / 1000 + 600)
                    + ",\"roles\":[\"" + role + "\"],\"perms\":[\""
                    + String.join("\",\"", permissions) + "\"]}");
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

    private static String token(String subject, String... roles) {
        return tokenAt(subject, 600, roles);
    }

    private static String tokenAt(String subject, long secondsFromNow, String... roles) {
        try {
            String header = base64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
            String claims = base64("{\"sub\":\"" + subject + "\",\"iss\":\"barezen-identity\","
                    + "\"aud\":\"barezen-api\",\"exp\":"
                    + (System.currentTimeMillis() / 1000 + secondsFromNow)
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

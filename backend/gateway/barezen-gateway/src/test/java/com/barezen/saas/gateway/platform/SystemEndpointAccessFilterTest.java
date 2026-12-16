package com.barezen.saas.gateway.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.barezen.saas.gateway.security.GatewayJwtVerifier;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;

/**
 * 系统端点鉴权：非 dev 必须有效令牌 + 平台管理员 + 查看权限；dev 放行。
 */
class SystemEndpointAccessFilterTest {

    private final GatewayJwtVerifier verifier = mock(GatewayJwtVerifier.class);

    private SystemEndpointAccessFilter filter(String[] profiles, boolean authEnabled) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return new SystemEndpointAccessFilter(verifier, environment, authEnabled);
    }

    private static WebFilterChain chain(AtomicBoolean invoked, AtomicReference<String> roles,
                                        AtomicReference<String> permissions) {
        return exchange -> {
            invoked.set(true);
            roles.set(exchange.getRequest().getHeaders().getFirst("X-BareZen-Roles"));
            permissions.set(exchange.getRequest().getHeaders()
                    .getFirst("X-BareZen-Permissions"));
            return exchange.getResponse().setComplete();
        };
    }

    private static MockServerWebExchange request(String path, String token) {
        MockServerHttpRequest.BaseBuilder<?> builder = MockServerHttpRequest.get(path);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        builder.header("X-BareZen-Roles", "ADMIN");
        return MockServerWebExchange.from(builder.build());
    }

    @Test
    void devProfileAllowsWithoutToken() {
        MockServerWebExchange exchange = request("/platform-api/v1/system/services", null);
        AtomicBoolean invoked = new AtomicBoolean();
        filter(new String[]{"dev"}, true).filter(exchange,
                chain(invoked, new AtomicReference<>(), new AtomicReference<>())).block();
        assertTrue(invoked.get());
    }

    @Test
    void environmentStaysPublic() {
        MockServerWebExchange exchange = request("/platform-api/v1/system/environment", null);
        AtomicBoolean invoked = new AtomicBoolean();
        filter(new String[]{"prod"}, true).filter(exchange,
                chain(invoked, new AtomicReference<>(), new AtomicReference<>())).block();
        assertTrue(invoked.get());
    }

    @Test
    void prodWithoutTokenIsRejected() {
        MockServerWebExchange exchange = request("/platform-api/v1/system/services", null);
        AtomicBoolean invoked = new AtomicBoolean();
        filter(new String[]{"prod"}, true).filter(exchange,
                chain(invoked, new AtomicReference<>(), new AtomicReference<>())).block();
        assertEquals(401, exchange.getResponse().getStatusCode().value());
        assertTrue(!invoked.get());
    }

    @Test
    void prodWithSpoofedHeadersAndBadTokenIsRejected() {
        when(verifier.verify("bad")).thenReturn(Optional.empty());
        MockServerWebExchange exchange = request("/platform-api/v1/system/queues", "bad");
        AtomicBoolean invoked = new AtomicBoolean();
        filter(new String[]{"prod"}, true).filter(exchange,
                chain(invoked, new AtomicReference<>(), new AtomicReference<>())).block();
        assertEquals(401, exchange.getResponse().getStatusCode().value());
        assertTrue(!invoked.get());
    }

    @Test
    void prodRequiresPlatformAdminAndPermission() {
        when(verifier.verify("user-token")).thenReturn(Optional.of(
                new GatewayJwtVerifier.Caller("u1", List.of("ADMIN"),
                        List.of("PLATFORM.SYSTEM.READ"))));
        MockServerWebExchange exchange = request("/platform-api/v1/system/services",
                "user-token");
        AtomicBoolean invoked = new AtomicBoolean();
        filter(new String[]{"prod"}, true).filter(exchange,
                chain(invoked, new AtomicReference<>(), new AtomicReference<>())).block();
        assertEquals(403, exchange.getResponse().getStatusCode().value());
        assertTrue(!invoked.get());
    }

    @Test
    void prodAllowsAdminAndInjectsVerifiedHeaders() {
        when(verifier.verify("admin-token")).thenReturn(Optional.of(
                new GatewayJwtVerifier.Caller("u1", List.of("PLATFORM_ADMIN"),
                        List.of("PLATFORM.SYSTEM.READ"))));
        MockServerWebExchange exchange = request("/platform-api/v1/system/services",
                "admin-token");
        AtomicBoolean invoked = new AtomicBoolean();
        AtomicReference<String> roles = new AtomicReference<>();
        AtomicReference<String> permissions = new AtomicReference<>();
        filter(new String[]{"prod"}, true).filter(exchange,
                chain(invoked, roles, permissions)).block();
        assertTrue(invoked.get());
        assertEquals("PLATFORM_ADMIN", roles.get());
        assertEquals("PLATFORM.SYSTEM.READ", permissions.get());
    }
}

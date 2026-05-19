package com.barezen.saas.gateway.security;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import com.barezen.saas.common.web.security.PermissionInterceptor;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 网关令牌校验过滤器。
 *
 * <p>只保护面向外部与管理端的 API 前缀；登录与环境端点是公开的。
 * 认证关闭时直接放行，仅用于本地开发。校验通过后把调用者信息写入
 * 内部请求头，并移除客户端伪造的同名头。</p>
 */
@Component
public class GatewayAuthFilter implements GlobalFilter, Ordered {

    static final String USER_HEADER = "X-BareZen-User-Id";
    static final String ROLES_HEADER = "X-BareZen-Roles";
    static final String PERMISSIONS_HEADER = "X-BareZen-Permissions";

    private static final List<String> PROTECTED_PREFIXES = List.of(
            "/admin-api/", "/console-api/",
            "/platform-api/v1/system/services");
    private static final String OPEN_API_PREFIX = "/open-api/";
    private static final List<String> PUBLIC_PATHS = List.of(
            "/platform-api/v1/auth/login",
            "/platform-api/v1/system/environment");

    private final BareZenSecurityProperties securityProperties;
    private final GatewayJwtVerifier verifier;
    private final ApiKeyVerifier apiKeyVerifier;
    private final ApiKeyRateLimiter rateLimiter;

    public GatewayAuthFilter(BareZenSecurityProperties securityProperties,
                             GatewayJwtVerifier verifier,
                             ApiKeyVerifier apiKeyVerifier,
                             ApiKeyRateLimiter rateLimiter) {
        this.securityProperties = securityProperties;
        this.verifier = verifier;
        this.apiKeyVerifier = apiKeyVerifier;
        this.rateLimiter = rateLimiter;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerWebExchange sanitized = stripInternalToken(exchange);
        String path = sanitized.getRequest().getURI().getPath();
        if (path.startsWith(OPEN_API_PREFIX)) {
            // 开放 API 始终要求 API Key，不受 dev 关闭 JWT 认证影响
            return verifyApiKey(sanitized, chain);
        }
        if (!securityProperties.isAuthenticationEnabled() || isPublic(path)) {
            return chain.filter(stripCallerHeaders(sanitized));
        }
        if (!isProtected(path)) {
            return chain.filter(stripCallerHeaders(sanitized));
        }

        String token = bearerToken(sanitized.getRequest().getHeaders());
        if (token == null) {
            return unauthorized(sanitized);
        }
        return verifier.verify(token)
                .map(caller -> sanitized.mutate()
                        .request(builder -> builder.headers(headers -> {
                            headers.remove(USER_HEADER);
                            headers.remove(ROLES_HEADER);
                            headers.remove(PERMISSIONS_HEADER);
                            headers.set(USER_HEADER, caller.userId());
                            headers.set(ROLES_HEADER, String.join(",", caller.roles()));
                            headers.set(PERMISSIONS_HEADER,
                                    String.join(",", caller.permissions()));
                        }))
                        .build())
                .map(chain::filter)
                .orElseGet(() -> unauthorized(sanitized));
    }

    private Mono<Void> verifyApiKey(ServerWebExchange exchange, GatewayFilterChain chain) {
        String apiKey = apiKeyOf(exchange.getRequest().getHeaders());
        if (apiKey == null) {
            return unauthorized(exchange);
        }
        return apiKeyVerifier.verify(apiKey)
                .flatMap(optional -> optional
                        .map(identity -> {
                            if (!rateLimiter.allow(identity.applicationId().toString())) {
                                return tooManyRequests(exchange);
                            }
                            return chain.filter(exchange.mutate()
                                .request(builder -> builder.headers(headers -> {
                                    headers.remove(USER_HEADER);
                                    headers.remove(ROLES_HEADER);
                                    headers.remove(PERMISSIONS_HEADER);
                                    headers.remove("X-BareZen-Tenant-Id");
                                    headers.remove("X-BareZen-Application-Id");
                                    headers.set("X-BareZen-Tenant-Id",
                                            identity.tenantId().toString());
                                    headers.set("X-BareZen-Application-Id",
                                            identity.applicationId().toString());
                                }))
                                .build());
                        })
                        .orElseGet(() -> unauthorized(exchange)));
    }

    private static String apiKeyOf(HttpHeaders headers) {
        String direct = headers.getFirst("X-Api-Key");
        if (direct != null && !direct.isBlank()) {
            return direct.trim();
        }
        String authorization = headers.getFirst(HttpHeaders.AUTHORIZATION);
        if (authorization != null && authorization.startsWith("Bearer ")) {
            String token = authorization.substring("Bearer ".length()).trim();
            return token.isEmpty() ? null : token;
        }
        return null;
    }

    private static boolean isPublic(String path) {
        return PUBLIC_PATHS.stream().anyMatch(path::equals);
    }

    private static boolean isProtected(String path) {
        return PROTECTED_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private static String bearerToken(HttpHeaders headers) {
        String authorization = headers.getFirst(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return null;
        }
        String token = authorization.substring("Bearer ".length()).trim();
        return token.isEmpty() ? null : token;
    }

    private static ServerWebExchange stripInternalToken(ServerWebExchange exchange) {
        if (exchange.getRequest().getHeaders()
                .getFirst(PermissionInterceptor.INTERNAL_TOKEN_HEADER) == null) {
            return exchange;
        }
        return exchange.mutate()
                .request(builder -> builder.headers(headers ->
                        headers.remove(PermissionInterceptor.INTERNAL_TOKEN_HEADER)))
                .build();
    }

    private static ServerWebExchange stripCallerHeaders(ServerWebExchange exchange) {
        if (exchange.getRequest().getHeaders().getFirst(USER_HEADER) == null
                && exchange.getRequest().getHeaders().getFirst(ROLES_HEADER) == null
                && exchange.getRequest().getHeaders().getFirst(PERMISSIONS_HEADER) == null) {
            return exchange;
        }
        return exchange.mutate()
                .request(builder -> builder.headers(headers -> {
                    headers.remove(USER_HEADER);
                    headers.remove(ROLES_HEADER);
                    headers.remove(PERMISSIONS_HEADER);
                }))
                .build();
    }

    private static Mono<Void> tooManyRequests(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set("Retry-After", "60");
        String body = "{\"data\":null,\"error\":{\"code\":\"COMMON_TOO_MANY_REQUESTS\","
                + "\"message\":\"请求过于频繁\",\"traceId\":null,\"timestamp\":\""
                + Instant.now() + "\",\"details\":{}}}";
        DataBuffer buffer = exchange.getResponse().bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8));
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    private static Mono<Void> unauthorized(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"data\":null,\"error\":{\"code\":\"COMMON_UNAUTHORIZED\","
                + "\"message\":\"未认证或认证已失效\",\"traceId\":null,\"timestamp\":\""
                + Instant.now() + "\",\"details\":{}}}";
        DataBuffer buffer = exchange.getResponse().bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8));
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }
}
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
    static final String TENANT_HEADER = "X-BareZen-Tenant-Id";
    static final String APPLICATION_HEADER = "X-BareZen-Application-Id";
    static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";
    private static final int MAX_PATH_LENGTH = 2048;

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
        ServerWebExchange sanitized = withClientAddress(stripInternalToken(exchange));
        if (isUnsafePath(sanitized)) {
            return badRequest(sanitized);
        }
        String path = sanitized.getRequest().getURI().getPath();
        if (path.startsWith(OPEN_API_PREFIX)) {
            // 开放 API 始终要求 API Key，不受 dev 关闭 JWT 认证影响
            return verifyApiKey(sanitized, chain);
        }
        if (isPublic(path)) {
            return chain.filter(stripCallerHeaders(sanitized));
        }
        if (!securityProperties.isAuthenticationEnabled()) {
            return optionalCaller(sanitized, chain);
        }
        if (!isProtected(path)) {
            return chain.filter(stripCallerHeaders(sanitized));
        }

        String token = bearerToken(sanitized.getRequest().getHeaders());
        if (token == null) {
            return unauthorized(sanitized);
        }
        return verifier.verify(token)
                .map(caller -> chain.filter(withCallerHeaders(sanitized, caller)))
                .orElseGet(() -> unauthorized(sanitized));
    }

    /**
     * 认证关闭时仍尝试解析有效令牌并注入调用者头，便于本地联调按用户维度查询。
     */
    private Mono<Void> optionalCaller(ServerWebExchange exchange, GatewayFilterChain chain) {
        String token = bearerToken(exchange.getRequest().getHeaders());
        if (token == null) {
            return chain.filter(stripCallerHeaders(exchange));
        }
        return verifier.verify(token)
                .map(caller -> chain.filter(withCallerHeaders(exchange, caller)))
                .orElseGet(() -> chain.filter(stripCallerHeaders(exchange)));
    }

    private static ServerWebExchange withCallerHeaders(ServerWebExchange exchange,
                                                       GatewayJwtVerifier.Caller caller) {
        return exchange.mutate()
                .request(builder -> builder.headers(headers -> {
                    headers.remove(USER_HEADER);
                    headers.remove(ROLES_HEADER);
                    headers.remove(PERMISSIONS_HEADER);
                    headers.remove(TENANT_HEADER);
                    headers.remove(APPLICATION_HEADER);
                    headers.set(USER_HEADER, caller.userId());
                    headers.set(ROLES_HEADER, String.join(",", caller.roles()));
                    headers.set(PERMISSIONS_HEADER, String.join(",", caller.permissions()));
                }))
                .build();
    }

    private Mono<Void> verifyApiKey(ServerWebExchange exchange, GatewayFilterChain chain) {
        String apiKey = apiKeyOf(exchange.getRequest().getHeaders());
        if (apiKey == null) {
            return unauthorized(exchange);
        }
        // 限流在验签之前：无效 Key 的爆破同时受地址配额约束，轮换 Key 无法绕过
        String address = exchange.getRequest().getRemoteAddress() == null
                ? "unknown"
                : exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
        if (!rateLimiter.allow(address, apiKey)) {
            return tooManyRequests(exchange);
        }
        return apiKeyVerifier.verify(apiKey)
                .flatMap(optional -> optional
                        .map(identity -> {
                            return chain.filter(exchange.mutate()
                                .request(builder -> builder.headers(headers -> {
                                    headers.remove(USER_HEADER);
                                    headers.remove(ROLES_HEADER);
                                    headers.remove(PERMISSIONS_HEADER);
                                    headers.remove(TENANT_HEADER);
                                    headers.remove(APPLICATION_HEADER);
                                    headers.set(TENANT_HEADER, identity.tenantId().toString());
                                    headers.set(APPLICATION_HEADER,
                                            identity.applicationId().toString());
                                }))
                                .build());
                        })
                        .orElseGet(() -> unauthorized(exchange)))
                .onErrorResume(TenantVerifierUnavailableException.class,
                        error -> serviceUnavailable(exchange));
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

    /**
     * 用直连对端地址重写 X-Forwarded-For，丢弃客户端伪造值。
     * 网关是公网唯一入口，下游服务据此记录真实来源地址。
     */
    private static ServerWebExchange withClientAddress(ServerWebExchange exchange) {
        String address = exchange.getRequest().getRemoteAddress() == null
                ? null
                : exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
        return exchange.mutate()
                .request(builder -> builder.headers(headers -> {
                    headers.remove(FORWARDED_FOR_HEADER);
                    headers.remove("Forwarded");
                    headers.remove("X-Real-IP");
                    if (address != null && !address.isBlank()) {
                        headers.set(FORWARDED_FOR_HEADER, address);
                    }
                }))
                .build();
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
                && exchange.getRequest().getHeaders().getFirst(PERMISSIONS_HEADER) == null
                && exchange.getRequest().getHeaders().getFirst(TENANT_HEADER) == null
                && exchange.getRequest().getHeaders().getFirst(APPLICATION_HEADER) == null) {
            return exchange;
        }
        return exchange.mutate()
                .request(builder -> builder.headers(headers -> {
                    headers.remove(USER_HEADER);
                    headers.remove(ROLES_HEADER);
                    headers.remove(PERMISSIONS_HEADER);
                    headers.remove(TENANT_HEADER);
                    headers.remove(APPLICATION_HEADER);
                }))
                .build();
    }

    /**
     * 拒绝包含目录穿越或编码斜杠的原始路径，避免经公开路由转到下游内部端点。
     */
    private static boolean isUnsafePath(ServerWebExchange exchange) {
        String rawPath = exchange.getRequest().getURI().getRawPath();
        if (rawPath == null || rawPath.length() > MAX_PATH_LENGTH) {
            return true;
        }
        String lower = rawPath.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("..")
                || lower.contains("%2e")
                || lower.contains("%2f")
                || lower.contains("%5c")
                || lower.contains("\\");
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

    private static Mono<Void> badRequest(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.BAD_REQUEST);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"data\":null,\"error\":{\"code\":\"COMMON_INVALID_ARGUMENT\","
                + "\"message\":\"请求路径不合法\",\"traceId\":null,\"timestamp\":\""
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

    private static Mono<Void> serviceUnavailable(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"data\":null,\"error\":{\"code\":\"COMMON_SERVICE_UNAVAILABLE\","
                + "\"message\":\"依赖服务暂时不可用\",\"traceId\":null,\"timestamp\":\""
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
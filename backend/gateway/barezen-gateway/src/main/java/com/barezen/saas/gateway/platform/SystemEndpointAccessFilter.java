package com.barezen.saas.gateway.platform;

import com.barezen.saas.gateway.security.GatewayJwtVerifier;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * 系统端点鉴权过滤器。
 *
 * <p>系统状态是网关进程内的控制器，DispatcherHandler 先于网关路由匹配，
 * GlobalFilter 不会执行；这里用 WebFilter 在进入控制器前统一校验：
 * 非 dev 环境必须携带有效令牌、PLATFORM_ADMIN 角色与 PLATFORM.SYSTEM.READ 权限，
 * 并把角色/权限写入请求头供控制器复核。客户端伪造的同名头在这里被覆盖。</p>
 */
@Component
public class SystemEndpointAccessFilter implements WebFilter, Ordered {

    static final String PREFIX = "/platform-api/v1/system/";
    static final String ENVIRONMENT_PATH = "/platform-api/v1/system/environment";

    static final String ROLES_HEADER = "X-BareZen-Roles";
    static final String PERMISSIONS_HEADER = "X-BareZen-Permissions";

    private static final String DEV_PROFILE = "dev";
    private static final String PLATFORM_ADMIN_ROLE = "PLATFORM_ADMIN";
    private static final String VIEW_SERVICES_PERMISSION = "PLATFORM.SYSTEM.READ";

    private final GatewayJwtVerifier verifier;
    private final Environment environment;
    private final boolean authenticationEnabled;

    public SystemEndpointAccessFilter(
            GatewayJwtVerifier verifier,
            Environment environment,
            @Value("${barezen.security.authentication-enabled:false}")
            boolean authenticationEnabled) {
        this.verifier = verifier;
        this.environment = environment;
        this.authenticationEnabled = authenticationEnabled;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getURI().getRawPath();
        if (!path.startsWith(PREFIX) || ENVIRONMENT_PATH.equals(path)) {
            return chain.filter(exchange);
        }
        if (isDevOnly()) {
            return chain.filter(exchange);
        }
        if (!authenticationEnabled) {
            return error(exchange, HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHORIZED",
                    "未认证或认证已失效");
        }
        String token = bearer(exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        if (token == null) {
            return error(exchange, HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHORIZED",
                    "未认证或认证已失效");
        }
        return verifier.verify(token)
                .map(caller -> {
                    boolean admin = caller.roles().stream()
                            .anyMatch(PLATFORM_ADMIN_ROLE::equalsIgnoreCase);
                    boolean permitted = caller.permissions().stream()
                            .anyMatch(VIEW_SERVICES_PERMISSION::equalsIgnoreCase);
                    if (!admin || !permitted) {
                        return error(exchange, HttpStatus.FORBIDDEN, "COMMON_FORBIDDEN",
                                "需要平台管理员权限");
                    }
                    ServerWebExchange mutated = exchange.mutate()
                            .request(builder -> builder.headers(headers -> {
                                headers.remove(ROLES_HEADER);
                                headers.remove(PERMISSIONS_HEADER);
                                headers.set(ROLES_HEADER, String.join(",", caller.roles()));
                                headers.set(PERMISSIONS_HEADER,
                                        String.join(",", caller.permissions()));
                            }))
                            .build();
                    return chain.filter(mutated);
                })
                .orElseGet(() -> error(exchange, HttpStatus.UNAUTHORIZED,
                        "COMMON_UNAUTHORIZED", "未认证或认证已失效"));
    }

    @Override
    public int getOrder() {
        // 必须在 DispatcherHandler（控制器）之前执行
        return Ordered.HIGHEST_PRECEDENCE + 100;
    }

    private boolean isDevOnly() {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length == 0) {
            return false;
        }
        for (String profile : profiles) {
            if (!DEV_PROFILE.equalsIgnoreCase(profile)) {
                return false;
            }
        }
        return true;
    }

    private static String bearer(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            return null;
        }
        String token = header.substring("Bearer ".length()).trim();
        return token.isEmpty() ? null : token;
    }

    private static Mono<Void> error(ServerWebExchange exchange, HttpStatus status,
                                    String code, String message) {
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"data\":null,\"error\":{\"code\":\"" + code + "\",\"message\":\""
                + message + "\",\"traceId\":null,\"timestamp\":\"" + Instant.now()
                + "\",\"details\":{}}}";
        DataBuffer buffer = exchange.getResponse().bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8));
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }
}

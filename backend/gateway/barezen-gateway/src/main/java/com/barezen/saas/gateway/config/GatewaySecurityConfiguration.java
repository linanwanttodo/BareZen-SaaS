package com.barezen.saas.gateway.config;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * 网关 CORS 配置。
 *
 * <p>来源来自环境白名单；禁止 * 与凭证同时使用；方法与头显式列出。
 * 开发环境允许四个前端本地端口。</p>
 */
@Configuration
public class GatewaySecurityConfiguration {

    @Bean
    public CorsWebFilter corsWebFilter(BareZenSecurityProperties properties) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource(new PathPatternParser());
        source.registerCorsConfiguration("/**", corsConfiguration(properties));
        return new CorsWebFilter(source);
    }

    /**
     * 构造 CORS 配置，测试直接复用此逻辑断言白名单行为。
     */
    public CorsConfiguration corsConfiguration(BareZenSecurityProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = properties.getCorsAllowedOrigins();
        if (!origins.isEmpty()) {
            config.setAllowedOrigins(origins);
        }
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of(
                "Authorization", "Content-Type", "X-Api-Key", "X-Request-Id", "traceparent"));
        config.setExposedHeaders(List.of(
                "X-Request-Id", "traceparent",
                "X-Total-Count", "X-Page", "X-Page-Size"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        return config;
    }
}

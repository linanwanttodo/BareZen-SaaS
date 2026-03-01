package com.barezen.saas.common.security.guard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 生产安全配置守卫。
 *
 * <p>非 dev 环境缺少 JWT/API Key 配置时启动失败；
 * dev 环境关闭认证时输出明确提示，不静默放行。</p>
 */
@Component
public class SecurityStartupGuard {

    private static final Logger log = LoggerFactory.getLogger(SecurityStartupGuard.class);

    private final BareZenSecurityProperties properties;
    private final Environment environment;

    public SecurityStartupGuard(BareZenSecurityProperties properties, Environment environment) {
        this.properties = properties;
        this.environment = environment;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        boolean dev = isDevProfile();
        if (dev) {
            if (!properties.isAuthenticationEnabled()) {
                log.warn("认证已关闭，仅限本地开发环境使用");
            }
            return;
        }

        List<String> missing = new ArrayList<>();
        if (properties.getJwtPublicKey() == null || properties.getJwtPublicKey().isBlank()) {
            missing.add("barezen.security.jwt-public-key");
        }
        if (properties.getJwtIssuer() == null || properties.getJwtIssuer().isBlank()) {
            missing.add("barezen.security.jwt-issuer");
        }
        if (properties.getJwtAudience() == null || properties.getJwtAudience().isBlank()) {
            missing.add("barezen.security.jwt-audience");
        }
        if (properties.getApiKeyConfig() == null || properties.getApiKeyConfig().isBlank()) {
            missing.add("barezen.security.api-key-config");
        }
        if (properties.getCorsAllowedOrigins().isEmpty()) {
            missing.add("barezen.security.cors.allowed-origins");
        }

        if (!missing.isEmpty()) {
            // 缺少安全配置时直接失败，不提供无认证回退
            String message = "生产环境缺少安全配置: " + String.join(", ", missing);
            log.error(message);
            throw new IllegalStateException(message);
        }
    }

    private boolean isDevProfile() {
        for (String profile : environment.getActiveProfiles()) {
            if (profile.toLowerCase(Locale.ROOT).equals("dev")) {
                return true;
            }
        }
        return false;
    }
}

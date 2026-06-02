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
 * <p>令牌校验在网关完成，服务本身不重复解析令牌；非 dev 环境要求
 * 认证开关开启且 CORS 白名单有效，否则启动失败。dev 环境关闭认证时
 * 输出明确提示，不静默放行。</p>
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

        List<String> problems = new ArrayList<>();
        if (!properties.isAuthenticationEnabled()) {
            problems.add("barezen.security.authentication-enabled 必须为 true");
        }
        if (properties.getCorsAllowedOrigins().isEmpty()) {
            problems.add("barezen.security.cors.allowed-origins 不能为空");
        }
        if (properties.getCorsAllowedOrigins().stream()
                .anyMatch(origin -> origin == null || origin.isBlank() || "*".equals(origin.trim()))) {
            problems.add("barezen.security.cors.allowed-origins 不允许通配符");
        }
        if (properties.getInternalToken() == null || properties.getInternalToken().isBlank()) {
            problems.add("barezen.security.internal-token 必须配置，否则内部服务调用会被拒绝");
        }
        String datasourceUrl = environment.getProperty("spring.datasource.url");
        if (datasourceUrl != null && !datasourceUrl.isBlank()) {
            String dbPassword = environment.getProperty("spring.datasource.password");
            if (dbPassword == null || dbPassword.isBlank()) {
                problems.add("spring.datasource.password 必须通过环境变量配置");
            }
        }
        String rabbitHost = environment.getProperty("spring.rabbitmq.host");
        if (rabbitHost != null && !rabbitHost.isBlank()) {
            String rabbitPassword = environment.getProperty("spring.rabbitmq.password");
            if (rabbitPassword == null || rabbitPassword.isBlank()) {
                problems.add("spring.rabbitmq.password 必须通过环境变量配置");
            }
        }

        if (!problems.isEmpty()) {
            // 缺少安全配置时直接失败，不提供无认证回退
            String message = "生产环境缺少安全配置: " + String.join(", ", problems);
            log.error(message);
            throw new IllegalStateException(message);
        }
    }

    private boolean isDevProfile() {
        String[] profiles = environment.getActiveProfiles();
        return profiles.length == 1 && profiles[0].toLowerCase(Locale.ROOT).equals("dev");
    }
}
